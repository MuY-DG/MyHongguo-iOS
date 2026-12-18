package hgbridge

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"slices"
	"strings"
	"testing"
	"time"

	"douyin/internal/hg"
	"douyin/internal/media"
)

type playbackService struct {
	hg.Service
	playback hg.Playback
	client   *http.Client
}

func (s playbackService) ResolvePlayback(context.Context, string) (hg.Playback, error) {
	return s.playback, nil
}

func (s playbackService) MediaClient() *http.Client { return s.client }

func TestMediaLeaseUsesBackupAndRecoversAfterProxyReset(t *testing.T) {
	video, err := os.ReadFile("../../testdata/silent.mp4")
	if err != nil {
		t.Fatal(err)
	}
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/backup.mp4" {
			w.WriteHeader(http.StatusServiceUnavailable)
			return
		}
		http.ServeContent(w, r, "video.mp4", time.Time{}, bytes.NewReader(video))
	}))
	defer upstream.Close()

	s := Service{client: playbackService{
		client: upstream.Client(),
		playback: hg.Playback{Streams: []hg.Stream{
			{URL: upstream.URL + "/primary.mp4", BackupURL: upstream.URL + "/backup.mp4"},
		}},
	}}
	t.Cleanup(s.ResetMedia)
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	lease, err := s.play(ctx, "episode", "auto")
	if err != nil {
		t.Fatal(err)
	}
	defer s.ReleaseMedia(lease.ID)

	if lease.ID == "" || !strings.HasPrefix(lease.URL, "http://127.0.0.1:") {
		t.Fatalf("invalid media lease: %+v", lease)
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, lease.URL, nil)
	if err != nil {
		t.Fatal(err)
	}
	req.Header.Set("Range", "bytes=0-63")
	res, err := upstream.Client().Do(req)
	if err != nil {
		t.Fatal(err)
	}
	body, err := io.ReadAll(res.Body)
	res.Body.Close()
	if err != nil || res.StatusCode != http.StatusPartialContent || !bytes.Equal(body, video[:64]) {
		t.Fatalf("unexpected read through backup: HTTP %d, %d bytes, %v", res.StatusCode, len(body), err)
	}

	s.ReleaseMedia(lease.ID)
	res, err = upstream.Client().Do(req)
	if err != nil {
		t.Fatal(err)
	}
	res.Body.Close()
	if res.StatusCode != http.StatusNotFound {
		t.Fatalf("released route returned HTTP %d", res.StatusCode)
	}

	// A suspended app can still have a player holding a URL from the old listener.
	old, err := s.play(ctx, "episode", "auto")
	if err != nil {
		t.Fatal(err)
	}
	defer s.ReleaseMedia(old.ID)
	if !s.CheckMediaAlive() {
		t.Fatal("active loopback listener reported dead")
	}
	genBefore := s.MediaGeneration()
	s.ResetMedia()
	if s.MediaGeneration() <= genBefore {
		t.Fatal("ResetMedia did not advance proxy generation")
	}
	if !s.CheckMediaAlive() {
		t.Fatal("idle loopback proxy should report alive when no listener is open")
	}
	if res, err := upstream.Client().Get(old.URL); err == nil {
		res.Body.Close()
		t.Fatal("old listener still accepts requests after reset")
	}

	fresh, err := s.play(ctx, "episode", "auto")
	if err != nil {
		t.Fatal(err)
	}
	defer s.ReleaseMedia(fresh.ID)
	s.ReleaseMedia(old.ID)
	res, err = upstream.Client().Get(fresh.URL)
	if err != nil {
		t.Fatal(err)
	}
	body, err = io.ReadAll(res.Body)
	res.Body.Close()
	if err != nil || res.StatusCode != http.StatusOK || !bytes.Equal(body, video) {
		t.Fatalf("reopened listener returned HTTP %d, %d bytes, %v", res.StatusCode, len(body), err)
	}
}

func TestCallHonorsCancelledRequest(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	cancel()
	s := Service{} // A canceled call must not enter the upstream client.
	if _, err := s.Call(ctx, Request{Action: "discover"}); !errors.Is(err, context.Canceled) {
		t.Fatalf("canceled request returned %v", err)
	}
}

func TestRuntimeLifecycleAndCancellation(t *testing.T) {
	var rt Runtime
	if rt.Initialized() {
		t.Fatal("expected uninitialized runtime")
	}
	// Safe no-ops before init.
	rt.ReleaseMedia("1")
	rt.ResetMedia()
	if !rt.CheckMediaAlive() {
		t.Fatal("uninitialized runtime should report alive")
	}
	if rt.MediaGeneration() != 0 {
		t.Fatalf("expected generation 0, got %d", rt.MediaGeneration())
	}

	token := rt.NewRequest()
	rt.Cancel(token)
	dir := t.TempDir()
	raw := rt.CallJSON(token, dir, []byte(`{"action":"discover"}`))
	rt.DeleteRequest(token)

	var env Response
	if err := json.Unmarshal(raw, &env); err != nil {
		t.Fatalf("invalid json response %q: %v", string(raw), err)
	}
	if env.Error == "" {
		t.Fatalf("expected cancellation error, got %+v", env)
	}

	// Deleted token should also fail immediately with cancellation.
	rawDeleted := rt.CallJSON(token, dir, []byte(`{"action":"discover"}`))
	var envDeleted Response
	if err := json.Unmarshal(rawDeleted, &envDeleted); err != nil || envDeleted.Error == "" {
		t.Fatalf("expected error for deleted token, got %q", string(rawDeleted))
	}
}

func TestPlaybackCandidatesPreserveSplitRenditions(t *testing.T) {
	pb := hg.Playback{
		Duration: 30 * time.Second, AudioURL: "https://example.test/audio", AudioBackupURL: "https://example.test/audio-backup",
		AudioInitRange: "0-199", AudioIndexRange: "200-349",
		Streams: []hg.Stream{
			{Definition: "1080p", URL: "https://example.test/1080", Width: 1920, Height: 1080, Bitrate: 2200, Codec: "h264", InitRange: "0-899"},
			{Definition: "720p", URL: "https://example.test/720", BackupURL: "https://example.test/720-backup", Width: 1280, Height: 720, Bitrate: 1100, Codec: "h264", InitRange: "0-699"},
		},
	}
	got := playbackCandidates(pb, "720p", media.StreamOptions{})
	if len(got) != 2 {
		t.Fatalf("got %d rendition candidates", len(got))
	}
	first, second := got[0].options.DASH, got[1].options.DASH
	if first == nil || second == nil {
		t.Fatal("split-track metadata was lost")
	}
	if !slices.Equal(first.Video.URLs, []string{pb.Streams[1].URL, pb.Streams[1].BackupURL}) ||
		!slices.Equal(second.Video.URLs, []string{pb.Streams[0].URL}) ||
		first.Video.InitRange != "0-699" || second.Video.InitRange != "0-899" {
		t.Fatalf("bad rendition order or mirror grouping: %+v, %+v", first.Video, second.Video)
	}
	if first.Audio == nil || !slices.Equal(first.Audio.URLs, []string{pb.AudioURL, pb.AudioBackupURL}) ||
		first.Audio.InitRange != pb.AudioInitRange || first.Audio.IndexRange != pb.AudioIndexRange ||
		first.Duration != pb.Duration {
		t.Fatalf("bad audio track or duration: %+v", first)
	}
}

type fakeCatalogService struct {
	hg.Service
	searchFilter  hg.SearchFilter
	discoverItems []hg.Series
	batchDetails  []hg.Series
	batchErr      error
}

func (f *fakeCatalogService) Search(_ context.Context, _, _ string, filter hg.SearchFilter) (hg.Page[hg.Series], error) {
	f.searchFilter = filter
	return hg.Page[hg.Series]{}, nil
}

func (f *fakeCatalogService) Discover(context.Context, string, string) (hg.Page[hg.Series], error) {
	return hg.Page[hg.Series]{Items: f.discoverItems, Cursor: "next", HasMore: true}, nil
}

func (f *fakeCatalogService) GetSeriesBatch(context.Context, []string) ([]hg.Series, error) {
	if f.batchErr != nil {
		return nil, f.batchErr
	}
	return f.batchDetails, nil
}

func TestSearchFilterMapping(t *testing.T) {
	fake := &fakeCatalogService{}
	s := Service{client: fake}
	cases := []struct {
		in   string
		want hg.SearchFilter
	}{
		{"", hg.SearchAll},
		{"全部", hg.SearchAll},
		{"真人剧", hg.SearchShortPlay},
		{string(hg.SearchShortPlay), hg.SearchShortPlay},
		{"漫剧", hg.SearchComic},
		{string(hg.SearchComic), hg.SearchComic},
		{"AI剧", hg.SearchAIComic},
		{string(hg.SearchAIComic), hg.SearchAIComic},
		{"影视剧", hg.SearchFilm},
		{string(hg.SearchFilm), hg.SearchFilm},
	}
	for _, tc := range cases {
		if _, err := s.Call(context.Background(), Request{Action: "search", Query: "修仙", Filter: tc.in}); err != nil {
			t.Fatalf("search(%q): %v", tc.in, err)
		}
		if fake.searchFilter != tc.want {
			t.Fatalf("search(%q) filter = %q, want %q", tc.in, fake.searchFilter, tc.want)
		}
	}
}

func TestFeedDiscoverStrictlySeparatesLiveActionAndComic(t *testing.T) {
	fake := &fakeCatalogService{
		discoverItems: []hg.Series{
			{ID: "1", Title: "真人一"},
			{ID: "2", Title: "漫剧一"},
			{ID: "3", Title: "解说一"},
			{ID: "4", Title: "待上线"},
		},
		batchDetails: []hg.Series{
			{ID: "1", Title: "真人一", ContentType: 1, ReleaseStatus: hg.ReleaseFinished},
			{ID: "2", Title: "漫剧一", ContentType: hg.ContentTypeMotionComic, ReleaseStatus: hg.ReleaseOngoing},
			{ID: "3", Title: "解说一", ContentType: hg.ContentTypePUGC, ReleaseStatus: hg.ReleaseFinished},
			{ID: "4", Title: "待上线", ContentType: hg.ContentTypeMotionComic, ReleaseStatus: hg.ReleaseUpcoming},
		},
	}
	s := Service{client: fake}

	gotComic, err := s.Call(context.Background(), Request{Action: "feed_discover", Channel: "漫剧", Scope: "漫剧"})
	if err != nil {
		t.Fatal(err)
	}
	comicPage := gotComic.(hg.Page[hg.Series])
	if len(comicPage.Items) != 1 || comicPage.Items[0].ID != "2" {
		t.Fatalf("comic scope items = %+v, want only id 2", comicPage.Items)
	}

	gotLive, err := s.Call(context.Background(), Request{Action: "feed_discover", Channel: "真人剧", Scope: "真人剧"})
	if err != nil {
		t.Fatal(err)
	}
	livePage := gotLive.(hg.Page[hg.Series])
	if len(livePage.Items) != 1 || livePage.Items[0].ID != "1" {
		t.Fatalf("live scope items = %+v, want only id 1", livePage.Items)
	}

	gotAll, err := s.Call(context.Background(), Request{Action: "feed_discover", Channel: "推荐", Scope: ""})
	if err != nil {
		t.Fatal(err)
	}
	allPage := gotAll.(hg.Page[hg.Series])
	if len(allPage.Items) != 3 {
		t.Fatalf("all scope items = %d, want 3 (skipping upcoming)", len(allPage.Items))
	}
}

func TestSeriesBatchAction(t *testing.T) {
	fake := &fakeCatalogService{
		batchDetails: []hg.Series{
			{ID: "1", Title: "剧A", CoverURL: "https://example.test/a.jpg"},
			{ID: "2", Title: "剧B", CoverURL: "https://example.test/b.jpg"},
		},
	}
	s := Service{client: fake}

	empty, err := s.Call(context.Background(), Request{Action: "series_batch"})
	if err != nil {
		t.Fatal(err)
	}
	if len(empty.([]hg.Series)) != 0 {
		t.Fatalf("expected empty batch result, got %+v", empty)
	}

	got, err := s.Call(context.Background(), Request{Action: "series_batch", SeriesIDs: []string{"1", "2"}})
	if err != nil {
		t.Fatal(err)
	}
	items := got.([]hg.Series)
	if len(items) != 2 || items[0].CoverURL != "https://example.test/a.jpg" {
		t.Fatalf("unexpected series_batch result: %+v", items)
	}
}

func TestMergeFeedSeriesPreservesMetadataAndFollowCount(t *testing.T) {
	summary := hg.Series{
		ID:            "1001",
		Title:         "示例短剧",
		Score:         "8800万热度",
		StatusText:    "全80集",
		ReleaseStatus: hg.ReleaseFinished,
		Tags:          []string{"甜宠"},
		Actors:        []string{"张三"},
		ContentType:   hg.ContentTypeShortSeries,
	}
	detail := hg.Series{
		ID:          "1001",
		Title:       "示例短剧",
		FollowCount: 13032345,
	}
	got := mergeFeedSeries(summary, detail)
	if got.FollowCount != 13032345 || got.Score != "8800万热度" || got.StatusText != "全80集" ||
		got.ReleaseStatus != hg.ReleaseFinished || len(got.Tags) != 1 || len(got.Actors) != 1 ||
		got.ContentType != hg.ContentTypeShortSeries {
		t.Fatalf("mergeFeedSeries lost fields: %+v", got)
	}
}

type fakeAccountClient struct {
	loggedIn       bool
	account        hg.Account
	uploaded       hg.CloudProgress
	cookies        map[string]string
	historyPages   map[int]hg.CloudHistoryPage
	favs           []hg.CloudFavorite
	deletedResvIDs []string
	deletedOnline  bool
	reportCooldown time.Duration
}

func (f *fakeAccountClient) LoggedIn() bool             { return f.loggedIn }
func (f *fakeAccountClient) CurrentAccount() hg.Account { return f.account }
func (f *fakeAccountClient) Logout() error {
	f.loggedIn = false
	f.account = hg.Account{}
	return nil
}
func (f *fakeAccountClient) QRGenerate(context.Context) (hg.QRCode, error) {
	return hg.QRCode{AttemptID: "a1", ImageBytes: []byte("png"), ExpiresAt: time.Unix(2000, 0)}, nil
}
func (f *fakeAccountClient) QRPoll(context.Context, string) (hg.QRPollResult, error) {
	return hg.QRPollResult{Status: hg.QRScanned}, nil
}
func (f *fakeAccountClient) QRComplete(context.Context, string) (hg.Account, error) {
	f.loggedIn = true
	f.account = hg.Account{UserID: "u1", Name: "扫码用户"}
	return f.account, nil
}
func (f *fakeAccountClient) QRCancel(string) {}
func (f *fakeAccountClient) CompleteCookieLogin(_ context.Context, cookies map[string]string) (hg.Account, error) {
	f.cookies = cookies
	f.loggedIn = true
	f.account = hg.Account{UserID: "u2", Name: "网页用户"}
	return f.account, nil
}
func (f *fakeAccountClient) AccountProfile(context.Context) (hg.Account, error) { return f.account, nil }
func (f *fakeAccountClient) CloudHistory(_ context.Context, bookType, offset, _ int) (hg.CloudHistoryPage, error) {
	if offset > 0 {
		return hg.CloudHistoryPage{}, nil
	}
	return f.historyPages[bookType], nil
}
func (f *fakeAccountClient) UploadCloudProgress(_ context.Context, p hg.CloudProgress) error {
	f.uploaded = p
	return nil
}
func (f *fakeAccountClient) CloudFavorites(context.Context) ([]hg.CloudFavorite, error) {
	return f.favs, nil
}
func (f *fakeAccountClient) SetCloudFavorite(_ context.Context, seriesID string, add bool) ([]hg.CloudFavorite, error) {
	if add {
		f.favs = append(f.favs, hg.CloudFavorite{Series: hg.Series{ID: seriesID}, CollectedAt: time.Unix(300, 0)})
	} else {
		f.favs = slices.DeleteFunc(f.favs, func(x hg.CloudFavorite) bool { return x.Series.ID == seriesID })
	}
	return f.favs, nil
}
func (f *fakeAccountClient) CloudReservations(_ context.Context, online bool) ([]hg.CloudReservation, error) {
	if online {
		return []hg.CloudReservation{{ItemID: "on-item-1", Series: hg.Series{ID: "on1"}, Online: true, Playable: true}}, nil
	}
	return []hg.CloudReservation{{ItemID: "up-item-1", Series: hg.Series{ID: "up1"}, Online: false, Playable: true}}, nil
}
func (f *fakeAccountClient) CloudReserve(context.Context, string) error { return nil }
func (f *fakeAccountClient) DeleteCloudReservations(_ context.Context, itemIDs []string, online bool) ([]hg.CloudReservation, error) {
	f.deletedResvIDs = append([]string(nil), itemIDs...)
	f.deletedOnline = online
	return []hg.CloudReservation{}, nil
}
func (f *fakeAccountClient) ReportCooldownRemaining() time.Duration { return f.reportCooldown }

func TestAccountAndCloudBridgeActions(t *testing.T) {
	acct := &fakeAccountClient{
		historyPages: map[int]hg.CloudHistoryPage{
			hg.BookTypeSeries: {
				Items: []hg.CloudProgress{
					{Series: hg.Series{ID: "s1", Title: "旧"}, EpisodeIndex: 2, UpdatedAt: time.Unix(100, 0)},
					{Series: hg.Series{ID: "s2", Title: "新"}, EpisodeIndex: 5, UpdatedAt: time.Unix(500, 0)},
				},
			},
			hg.BookTypeSingle: {
				Items: []hg.CloudProgress{
					{Series: hg.Series{ID: "s1", Title: "更新"}, EpisodeIndex: 3, UpdatedAt: time.Unix(600, 0)},
				},
			},
		},
	}
	s := Service{account: acct}
	ctx := context.Background()

	acc, err := s.Call(ctx, Request{Action: "web_login_complete", Cookies: map[string]string{"sessionid": "abc"}})
	if err != nil {
		t.Fatal(err)
	}
	if acc.(hg.Account).Name != "网页用户" || acct.cookies["sessionid"] != "abc" {
		t.Fatalf("unexpected web login result: %+v", acc)
	}

	histRaw, err := s.Call(ctx, Request{Action: "cloud_history"})
	if err != nil {
		t.Fatal(err)
	}
	hist := histRaw.([]CloudProgressDTO)
	if len(hist) != 2 || hist[0].Series.ID != "s1" || hist[0].EpisodeIndex != 3 || hist[1].Series.ID != "s2" {
		t.Fatalf("unexpected merged cloud history: %+v", hist)
	}

	if _, err := s.Call(ctx, Request{
		Action: "cloud_upload_progress", SeriesID: "s1", EpisodeID: "e3",
		EpisodeIndex: 3, PositionMS: 12500, DurationMS: 60000, ContentType: hg.ContentTypePUGC,
	}); err != nil {
		t.Fatal(err)
	}
	if acct.uploaded.Position != 12500*time.Millisecond || acct.uploaded.BookType != hg.BookTypeSingle {
		t.Fatalf("unexpected uploaded progress: %+v", acct.uploaded)
	}

	favsRaw, err := s.Call(ctx, Request{Action: "cloud_set_favorite", SeriesID: "s9", Add: true})
	if err != nil {
		t.Fatal(err)
	}
	if len(favsRaw.([]CloudFavoriteDTO)) != 1 {
		t.Fatalf("unexpected favorites: %+v", favsRaw)
	}

	resvRaw, err := s.Call(ctx, Request{Action: "cloud_reservations"})
	if err != nil {
		t.Fatal(err)
	}
	resv := resvRaw.(CloudReservationsDTO)
	if len(resv.Upcoming) != 1 || resv.Upcoming[0].ItemID != "up-item-1" || len(resv.Online) != 1 || resv.Online[0].ItemID != "on-item-1" {
		t.Fatalf("unexpected reservations: %+v", resv)
	}

	delRaw, err := s.Call(ctx, Request{Action: "cloud_delete_reservations", ItemIDs: []string{"up-item-1"}, Online: false})
	if err != nil {
		t.Fatal(err)
	}
	if len(delRaw.([]CloudReservationDTO)) != 0 || !slices.Equal(acct.deletedResvIDs, []string{"up-item-1"}) || acct.deletedOnline {
		t.Fatalf("unexpected delete reservation result: %+v, deleted=%v online=%v", delRaw, acct.deletedResvIDs, acct.deletedOnline)
	}

	acct.reportCooldown = 4500 * time.Millisecond
	stateRaw, err := s.Call(ctx, Request{Action: "account_state"})
	if err != nil {
		t.Fatal(err)
	}
	state := stateRaw.(AccountStateDTO)
	if !state.SignedIn || state.ReportCooldownSec != 5 {
		t.Fatalf("unexpected account state with cooldown: %+v", state)
	}
}

func TestPlayRejectsByteVC2OnlyStreams(t *testing.T) {
	s := Service{client: playbackService{
		playback: hg.Playback{Streams: []hg.Stream{
			{URL: "https://example.test/vvc.mp4", Codec: "bytevc2"},
		}},
	}}
	_, err := s.play(context.Background(), "ep1", "auto")
	if err == nil || !strings.Contains(strings.ToLower(err.Error()), "bytevc2") {
		t.Fatalf("expected unsupported codec error, got %v", err)
	}
}
