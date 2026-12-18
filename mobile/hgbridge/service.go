package hgbridge

import (
	"cmp"
	"context"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"runtime"
	"slices"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"douyin/internal/hg"
	"douyin/internal/media"
)

// Request is the platform-agnostic JSON request envelope shared by iOS and Android bridges.
type Request struct {
	Action       string
	Query        string
	Channel      string
	Scope        string
	Filter       string
	Cursor       string
	SeriesID     string
	SeriesIDs    []string
	ItemIDs      []string
	Online       bool
	EpisodeID    string
	CommentID    string
	UserID       string
	Content      string
	Board        string
	Selected     map[string]string
	Date         string
	Quality      string
	StartMS      int64
	AttemptID    string
	Cookies      map[string]string
	Add          bool
	Title        string
	CoverURL     string
	EpisodeIndex int
	EpisodeCount int
	PositionMS   int64
	DurationMS   int64
	BookType     int
	ContentType  int
}

// Response is the JSON reply envelope returned to native mobile clients.
type Response struct {
	Value any    `json:"value,omitempty"`
	Error string `json:"error,omitempty"`
}

type accountClient interface {
	LoggedIn() bool
	CurrentAccount() hg.Account
	Logout() error
	QRGenerate(ctx context.Context) (hg.QRCode, error)
	QRPoll(ctx context.Context, attemptID string) (hg.QRPollResult, error)
	QRComplete(ctx context.Context, attemptID string) (hg.Account, error)
	QRCancel(attemptID string)
	CompleteCookieLogin(ctx context.Context, cookies map[string]string) (hg.Account, error)
	AccountProfile(ctx context.Context) (hg.Account, error)
	CloudHistory(ctx context.Context, bookType, offset, limit int) (hg.CloudHistoryPage, error)
	UploadCloudProgress(ctx context.Context, p hg.CloudProgress) error
	CloudFavorites(ctx context.Context) ([]hg.CloudFavorite, error)
	SetCloudFavorite(ctx context.Context, seriesID string, add bool) ([]hg.CloudFavorite, error)
	CloudReservations(ctx context.Context, online bool) ([]hg.CloudReservation, error)
	CloudReserve(ctx context.Context, seriesID string) error
	DeleteCloudReservations(ctx context.Context, itemIDs []string, online bool) ([]hg.CloudReservation, error)
	ReportCooldownRemaining() time.Duration
}

// Service owns the Hongguo API client, account sync client, and loopback media proxy.
type Service struct {
	client  hg.Service
	account accountClient
	proxy   media.LoopbackProxy
	nextID  atomic.Uint64
	routes  sync.Map
}

// NewService creates a Service backed by profile data stored in directory.
func NewService(directory string) (*Service, error) {
	if err := os.MkdirAll(directory, 0700); err != nil {
		return nil, err
	}
	client, err := hg.New(hg.Config{ProfileDir: directory, Direct: true})
	if err != nil {
		return nil, err
	}
	return &Service{
		client:  client,
		account: hg.NewAccountService(client),
	}, nil
}

// TimeoutForAction returns the request timeout appropriate for a bridge action.
func TimeoutForAction(action string) time.Duration {
	if action == "cloud_history" {
		return 40 * time.Second
	}
	return 25 * time.Second
}

// EncodeResponse serializes a bridge response envelope to JSON UTF-8 bytes.
func EncodeResponse(value any, err error) []byte {
	result := Response{Value: value}
	if err != nil {
		result = Response{Error: hg.ClassifyError(err).Message}
	}
	data, marshalErr := json.Marshal(result)
	if marshalErr != nil {
		return []byte(`{"error":"无法读取服务响应"}`)
	}
	return data
}

type requestContext struct {
	ctx    context.Context
	cancel context.CancelFunc
}

// Runtime manages singleton Service initialization and cancellable native request tokens.
type Runtime struct {
	once     sync.Once
	service  atomic.Pointer[Service]
	initErr  error
	nextReq  atomic.Uint64
	requests sync.Map
}

// NewRequest creates a cancellable request handle for native callers.
func (r *Runtime) NewRequest() uint64 {
	ctx, cancel := context.WithCancel(context.Background())
	id := r.nextReq.Add(1)
	r.requests.Store(id, requestContext{ctx: ctx, cancel: cancel})
	return id
}

// Cancel cancels an in-flight request by token. Safe for unknown or already-deleted tokens.
func (r *Runtime) Cancel(token uint64) {
	if v, ok := r.requests.Load(token); ok {
		v.(requestContext).cancel()
	}
}

// DeleteRequest cancels and releases a request handle.
func (r *Runtime) DeleteRequest(token uint64) {
	if v, ok := r.requests.LoadAndDelete(token); ok {
		v.(requestContext).cancel()
	}
}

// CallJSON decodes a JSON Request, initializes the singleton Service if needed, invokes it,
// and returns the JSON-encoded Response envelope.
func (r *Runtime) CallJSON(token uint64, directory string, input []byte) []byte {
	var req Request
	if err := json.Unmarshal(input, &req); err != nil {
		return EncodeResponse(nil, err)
	}
	r.once.Do(func() {
		s, err := NewService(directory)
		r.initErr = err
		r.service.Store(s)
	})
	if r.initErr != nil {
		return EncodeResponse(nil, r.initErr)
	}
	parentCtx := context.Background()
	if token != 0 {
		if v, ok := r.requests.Load(token); ok {
			parentCtx = v.(requestContext).ctx
		} else {
			return EncodeResponse(nil, context.Canceled)
		}
	}
	ctx, cancel := context.WithTimeout(parentCtx, TimeoutForAction(req.Action))
	defer cancel()
	value, err := r.service.Load().Call(ctx, req)
	return EncodeResponse(value, err)
}

// ReleaseMedia releases a loopback media lease if the service has been initialized.
func (r *Runtime) ReleaseMedia(id string) {
	if s := r.service.Load(); s != nil && id != "" {
		s.ReleaseMedia(id)
	}
}

// ResetMedia closes the loopback proxy listener and idle HTTP connections.
func (r *Runtime) ResetMedia() {
	if s := r.service.Load(); s != nil {
		s.ResetMedia()
	}
}

// CheckMediaAlive verifies that the loopback proxy is healthy (or idle).
func (r *Runtime) CheckMediaAlive() bool {
	if s := r.service.Load(); s != nil {
		return s.CheckMediaAlive()
	}
	return true
}

// MediaGeneration returns the current loopback proxy generation counter.
func (r *Runtime) MediaGeneration() uint64 {
	if s := r.service.Load(); s != nil {
		return s.MediaGeneration()
	}
	return 0
}

// Initialized reports whether the runtime's underlying Service has been created.
func (r *Runtime) Initialized() bool {
	return r.service.Load() != nil
}

// Call executes a single bridge action against the Hongguo service.
func (s *Service) Call(ctx context.Context, r Request) (any, error) {
	if err := ctx.Err(); err != nil {
		return nil, err
	}
	switch r.Action {
	case "discover":
		return s.client.Discover(ctx, r.Channel, r.Cursor)
	case "feed_discover":
		return s.feedDiscover(ctx, r.Channel, r.Scope, r.Cursor)
	case "search":
		return s.client.Search(ctx, r.Query, r.Cursor, parseSearchFilter(r.Filter))
	case "suggest":
		return s.client.Suggest(ctx, r.Query)
	case "hot":
		return s.client.HotSearch(ctx)
	case "rank":
		return s.client.ShortRank(ctx, r.Content, r.Board, r.Cursor)
	case "filters":
		return s.client.ShortFilterPanel(ctx, r.Channel)
	case "category":
		return s.client.ShortFilter(ctx, r.Channel, r.Selected, r.Cursor)
	case "new":
		return s.client.NewReleases(ctx, r.Date, r.Cursor)
	case "series":
		return s.client.GetSeries(ctx, r.SeriesID)
	case "series_batch":
		if len(r.SeriesIDs) == 0 {
			return []hg.Series{}, nil
		}
		return s.client.GetSeriesBatch(ctx, r.SeriesIDs)
	case "episodes":
		return s.client.ListEpisodes(ctx, r.SeriesID)
	case "seasons":
		return s.client.Seasons(ctx, r.SeriesID)
	case "related":
		return s.client.SeriesRecommend(ctx, r.SeriesID)
	case "person":
		return s.client.Person(ctx, r.UserID)
	case "works":
		return s.client.PersonWorks(ctx, r.UserID, r.Cursor)
	case "reviews":
		return s.client.ListSeriesComments(ctx, r.SeriesID, r.Cursor)
	case "comments":
		return s.client.ListEpisodeComments(ctx, r.SeriesID, r.EpisodeID, r.Cursor)
	case "replies":
		if r.EpisodeID == "" {
			return s.client.ListSeriesReplies(ctx, r.SeriesID, r.CommentID, r.Cursor)
		}
		return s.client.ListEpisodeReplies(ctx, r.SeriesID, r.EpisodeID, r.CommentID, r.Cursor)
	case "danmaku":
		return s.client.ListDanmaku(ctx, r.SeriesID, r.EpisodeID, r.StartMS, r.Cursor)
	case "play":
		return s.play(ctx, r.EpisodeID, r.Quality)
	case "image":
		return s.client.Image(ctx, r.Query)
	case "reset":
		return true, s.client.ResetDevice(ctx)
	case "account_state":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		cooldownSec := int64(0)
		if rem := acct.ReportCooldownRemaining(); rem > 0 {
			cooldownSec = int64((rem + time.Second - 1) / time.Second)
		}
		return AccountStateDTO{
			SignedIn:          acct.LoggedIn(),
			Account:           acct.CurrentAccount(),
			ReportCooldownSec: cooldownSec,
		}, nil
	case "account_profile":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		return acct.AccountProfile(ctx)
	case "account_logout":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		return true, acct.Logout()
	case "qr_generate":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		qr, err := acct.QRGenerate(ctx)
		if err != nil {
			return nil, err
		}
		return QRCodeDTO{
			AttemptID:   qr.AttemptID,
			ImageBase64: base64.StdEncoding.EncodeToString(qr.ImageBytes),
			ExpiresAt:   qr.ExpiresAt.Unix(),
		}, nil
	case "qr_poll":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		res, err := acct.QRPoll(ctx, r.AttemptID)
		if err != nil {
			return nil, err
		}
		out := QRPollDTO{Status: qrStatusName(res.Status)}
		if len(res.ImageBytes) > 0 {
			out.ImageBase64 = base64.StdEncoding.EncodeToString(res.ImageBytes)
		}
		return out, nil
	case "qr_complete":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		return acct.QRComplete(ctx, r.AttemptID)
	case "qr_cancel":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		acct.QRCancel(r.AttemptID)
		return true, nil
	case "web_login_complete":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		return acct.CompleteCookieLogin(ctx, r.Cookies)
	case "cloud_history":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		items, err := hg.ReadCloudHistory(ctx, acct)
		if err != nil {
			return nil, err
		}
		out := make([]CloudProgressDTO, 0, len(items))
		for _, item := range items {
			if item.Series.ID == "" {
				continue
			}
			out = append(out, mapCloudProgressDTO(item))
		}
		return out, nil
	case "cloud_upload_progress":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		p := hg.CloudProgress{
			Series: hg.Series{
				ID:           r.SeriesID,
				Title:        r.Title,
				CoverURL:     r.CoverURL,
				EpisodeCount: r.EpisodeCount,
				ContentType:  r.ContentType,
			},
			EpisodeID:    r.EpisodeID,
			EpisodeIndex: r.EpisodeIndex,
			Position:     time.Duration(r.PositionMS) * time.Millisecond,
			Duration:     time.Duration(r.DurationMS) * time.Millisecond,
			UpdatedAt:    time.Now(),
			EpisodeCount: r.EpisodeCount,
			BookType:     cmp.Or(r.BookType, hg.BookTypeForContent(r.ContentType)),
		}
		return true, acct.UploadCloudProgress(ctx, p)
	case "cloud_favorites":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		favs, err := acct.CloudFavorites(ctx)
		if err != nil {
			return nil, err
		}
		return mapCloudFavoriteDTOs(favs), nil
	case "cloud_set_favorite":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		favs, err := acct.SetCloudFavorite(ctx, r.SeriesID, r.Add)
		if err != nil {
			return nil, err
		}
		return mapCloudFavoriteDTOs(favs), nil
	case "cloud_reservations":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		upcoming, err := acct.CloudReservations(ctx, false)
		if err != nil {
			return nil, err
		}
		online, err := acct.CloudReservations(ctx, true)
		if err != nil {
			return nil, err
		}
		return CloudReservationsDTO{
			Upcoming: mapCloudReservationDTOs(upcoming),
			Online:   mapCloudReservationDTOs(online),
		}, nil
	case "cloud_reserve":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		return true, acct.CloudReserve(ctx, r.SeriesID)
	case "cloud_delete_reservations":
		acct, err := s.requireAccount()
		if err != nil {
			return nil, err
		}
		updated, err := acct.DeleteCloudReservations(ctx, r.ItemIDs, r.Online)
		if err != nil {
			return nil, err
		}
		return mapCloudReservationDTOs(updated), nil
	default:
		return nil, errors.New("未知的 MuYbaby 操作")
	}
}

func (s *Service) requireAccount() (accountClient, error) {
	if s.account == nil {
		return nil, hg.ErrNoProfileDir
	}
	return s.account, nil
}

func parseSearchFilter(raw string) hg.SearchFilter {
	switch strings.TrimSpace(raw) {
	case "", "全部":
		return hg.SearchAll
	case string(hg.SearchShortPlay), "真人剧", "短剧":
		return hg.SearchShortPlay
	case string(hg.SearchComic), "漫剧":
		return hg.SearchComic
	case string(hg.SearchAIComic), "AI剧":
		return hg.SearchAIComic
	case string(hg.SearchFilm), "影视剧":
		return hg.SearchFilm
	default:
		return hg.SearchFilter(strings.TrimSpace(raw))
	}
}

func (s *Service) feedDiscover(ctx context.Context, channel, scope, cursor string) (hg.Page[hg.Series], error) {
	page, err := s.client.Discover(ctx, channel, cursor)
	if err != nil {
		return hg.Page[hg.Series]{}, err
	}
	if len(page.Items) == 0 {
		return page, nil
	}
	ids := make([]string, 0, len(page.Items))
	for _, item := range page.Items {
		if item.ID != "" {
			ids = append(ids, item.ID)
		}
	}
	hydrated := map[string]hg.Series{}
	if len(ids) > 0 {
		batchCtx, cancel := context.WithTimeout(ctx, 6*time.Second)
		details, batchErr := s.client.GetSeriesBatch(batchCtx, ids)
		cancel()
		if batchErr == nil {
			for _, detail := range details {
				if detail.ID != "" {
					hydrated[detail.ID] = detail
				}
			}
		}
	}
	out := make([]hg.Series, 0, len(page.Items))
	for _, item := range page.Items {
		if item.ID == "" {
			continue
		}
		merged := item
		if detail, ok := hydrated[item.ID]; ok {
			merged = mergeFeedSeries(item, detail)
		}
		if merged.IsUpcoming() {
			continue
		}
		if !matchesFeedScope(merged.ContentType, scope) {
			continue
		}
		out = append(out, merged)
	}
	page.Items = out
	return page, nil
}

func mergeFeedSeries(summary, detail hg.Series) hg.Series {
	merged := detail
	if merged.ID == "" {
		merged.ID = summary.ID
	}
	if merged.Title == "" {
		merged.Title = summary.Title
	}
	if merged.CoverURL == "" {
		merged.CoverURL = summary.CoverURL
	}
	if merged.Abstract == "" {
		merged.Abstract = summary.Abstract
	}
	if merged.Score == "" {
		merged.Score = summary.Score
	}
	if merged.Category == "" {
		merged.Category = summary.Category
	}
	if merged.StatusText == "" {
		merged.StatusText = summary.StatusText
	}
	if merged.EpisodeCount == 0 {
		merged.EpisodeCount = summary.EpisodeCount
	}
	if merged.ReleaseStatus == hg.ReleaseUnknown {
		merged.ReleaseStatus = summary.ReleaseStatus
	}
	if len(merged.Tags) == 0 && len(summary.Tags) > 0 {
		merged.Tags = summary.Tags
	}
	if len(merged.Actors) == 0 && len(summary.Actors) > 0 {
		merged.Actors = summary.Actors
	}
	if merged.ContentType == 0 {
		merged.ContentType = summary.ContentType
	}
	if merged.FollowCount == 0 {
		merged.FollowCount = summary.FollowCount
	}
	return merged
}

func matchesFeedScope(contentType int, scope string) bool {
	switch strings.TrimSpace(scope) {
	case "漫剧":
		return contentType == 0 || contentType == hg.ContentTypeMotionComic
	case "真人剧", "短剧":
		return contentType != hg.ContentTypeMotionComic && contentType != hg.ContentTypePUGC
	default:
		return true
	}
}

type AccountStateDTO struct {
	SignedIn          bool       `json:"SignedIn"`
	Account           hg.Account `json:"Account"`
	ReportCooldownSec int64      `json:"ReportCooldownSec,omitempty"`
}

type QRCodeDTO struct {
	AttemptID   string `json:"AttemptID"`
	ImageBase64 string `json:"ImageBase64"`
	ExpiresAt   int64  `json:"ExpiresAt"`
}

type QRPollDTO struct {
	Status      string `json:"Status"`
	ImageBase64 string `json:"ImageBase64,omitempty"`
}

func qrStatusName(status hg.QRStatus) string {
	switch status {
	case hg.QRWaiting:
		return "waiting"
	case hg.QRScanned:
		return "scanned"
	case hg.QRRefreshed:
		return "refreshed"
	case hg.QRExpired:
		return "expired"
	case hg.QRCancelled:
		return "cancelled"
	case hg.QRConfirmed:
		return "confirmed"
	default:
		return "waiting"
	}
}

type CloudProgressDTO struct {
	Series       hg.Series `json:"Series"`
	EpisodeID    string    `json:"EpisodeID"`
	EpisodeIndex int       `json:"EpisodeIndex"`
	PositionMS   int64     `json:"PositionMS"`
	DurationMS   int64     `json:"DurationMS"`
	UpdatedAt    int64     `json:"UpdatedAt"`
	EpisodeCount int       `json:"EpisodeCount"`
	BookType     int       `json:"BookType"`
}

type CloudFavoriteDTO struct {
	Series      hg.Series `json:"Series"`
	CollectedAt int64     `json:"CollectedAt"`
}

type CloudReservationDTO struct {
	ItemID      string    `json:"ItemID"`
	Series      hg.Series `json:"Series"`
	Online      bool      `json:"Online"`
	Playable    bool      `json:"Playable"`
	PublishAt   int64     `json:"PublishAt"`
	PublishText string    `json:"PublishText"`
}

type CloudReservationsDTO struct {
	Upcoming []CloudReservationDTO `json:"Upcoming"`
	Online   []CloudReservationDTO `json:"Online"`
}

func mapCloudProgressDTO(p hg.CloudProgress) CloudProgressDTO {
	var updated int64
	if !p.UpdatedAt.IsZero() {
		updated = p.UpdatedAt.Unix()
	}
	return CloudProgressDTO{
		Series:       p.Series,
		EpisodeID:    p.EpisodeID,
		EpisodeIndex: p.EpisodeIndex,
		PositionMS:   p.Position.Milliseconds(),
		DurationMS:   p.Duration.Milliseconds(),
		UpdatedAt:    updated,
		EpisodeCount: p.EpisodeCount,
		BookType:     p.BookType,
	}
}

func mapCloudFavoriteDTOs(items []hg.CloudFavorite) []CloudFavoriteDTO {
	out := make([]CloudFavoriteDTO, 0, len(items))
	for _, f := range items {
		var collected int64
		if !f.CollectedAt.IsZero() {
			collected = f.CollectedAt.Unix()
		}
		out = append(out, CloudFavoriteDTO{
			Series:      f.Series,
			CollectedAt: collected,
		})
	}
	return out
}

func mapCloudReservationDTOs(items []hg.CloudReservation) []CloudReservationDTO {
	out := make([]CloudReservationDTO, 0, len(items))
	for _, r := range items {
		var publish int64
		if !r.PublishAt.IsZero() {
			publish = r.PublishAt.Unix()
		}
		out = append(out, CloudReservationDTO{
			ItemID:      r.ItemID,
			Series:      r.Series,
			Online:      r.Online,
			Playable:    r.Playable,
			PublishAt:   publish,
			PublishText: r.PublishText,
		})
	}
	return out
}

type MediaLease struct {
	ID  string
	URL string
}

func (s *Service) play(ctx context.Context, episodeID, quality string) (MediaLease, error) {
	pb, err := s.client.ResolvePlayback(ctx, episodeID)
	if err != nil {
		return MediaLease{}, err
	}
	if codec := hg.UnsupportedCodec(pb); codec != "" {
		info := hg.ClassifyError(&hg.UnsupportedCodecError{Codec: codec})
		return MediaLease{}, errors.New(info.Message)
	}
	opts := media.StreamOptions{Client: s.client.MediaClient()}
	if pb.Protected {
		opts.DecryptKey, err = hg.DecodeKeyHex(pb.KeyHex)
		if err != nil {
			return MediaLease{}, err
		}
	}
	candidates := playbackCandidates(pb, quality, opts)
	lastErr := errors.New("当前剧集没有可用的播放地址")
	for i, candidate := range candidates {
		if ctx.Err() != nil {
			return MediaLease{}, ctx.Err()
		}
		attempt := ctx
		cancel := func() {}
		if i < len(candidates)-1 {
			attempt, cancel = context.WithTimeout(ctx, 8*time.Second)
		}
		address, release, err := s.proxy.Expose(attempt, candidate.source, candidate.options)
		cancel()
		if err != nil {
			lastErr = err
			continue
		}
		id := fmt.Sprint(s.nextID.Add(1))
		s.routes.Store(id, release)
		return MediaLease{ID: id, URL: address}, nil
	}
	return MediaLease{}, lastErr
}

type playbackCandidate struct {
	source  string
	options media.StreamOptions
}

func playbackCandidates(pb hg.Playback, quality string, opts media.StreamOptions) []playbackCandidate {
	audioURLs := nonEmptyURLs(pb.AudioURL, pb.AudioBackupURL)
	if len(audioURLs) == 0 {
		_, sources := hg.SelectStream(pb, quality, false)
		out := make([]playbackCandidate, 0, len(sources))
		for _, source := range sources {
			out = append(out, playbackCandidate{source: source, options: opts})
		}
		return out
	}

	// Keep alternate URLs grouped by rendition: their init/index byte ranges
	// are not interchangeable across different resolutions.
	streams := hg.OrderedStreams(pb, quality, false)
	out := make([]playbackCandidate, 0, len(streams))
	for _, video := range streams {
		videoURLs := nonEmptyURLs(video.URL, video.BackupURL)
		if len(videoURLs) == 0 {
			continue
		}
		dash := opts
		dash.DASH = &media.DASHSource{
			Video: media.DASHTrack{
				URLs: videoURLs, InitRange: video.InitRange, IndexRange: video.IndexRange,
				Bandwidth: int(video.Bitrate), Codecs: video.Codec, Width: video.Width, Height: video.Height,
				DecryptKey: opts.DecryptKey,
			},
			Audio: &media.DASHTrack{
				URLs: audioURLs, InitRange: pb.AudioInitRange, IndexRange: pb.AudioIndexRange,
				DecryptKey: opts.DecryptKey,
			},
			Duration:       pb.Duration,
			ForceMuxedFMP4: runtime.GOOS == "android",
		}
		out = append(out, playbackCandidate{source: videoURLs[0], options: dash})
	}
	return out
}

func nonEmptyURLs(urls ...string) []string {
	var out []string
	for _, raw := range urls {
		u := strings.TrimSpace(raw)
		if u != "" && !slices.Contains(out, u) {
			out = append(out, u)
		}
	}
	return out
}

// ReleaseMedia tears down a single loopback proxy route by lease ID.
func (s *Service) ReleaseMedia(id string) {
	if release, ok := s.routes.LoadAndDelete(id); ok {
		release.(func())()
	}
}

// ResetMedia closes the loopback proxy listener and idle HTTP connections.
func (s *Service) ResetMedia() {
	s.proxy.Close()
	if s.client != nil && s.client.MediaClient() != nil {
		s.client.MediaClient().CloseIdleConnections()
	}
}

// CheckMediaAlive checks whether the loopback listener is still serving requests.
func (s *Service) CheckMediaAlive() bool {
	if s.proxy.Alive() {
		return true
	}
	if s.client != nil && s.client.MediaClient() != nil {
		s.client.MediaClient().CloseIdleConnections()
	}
	return false
}

// MediaGeneration returns the monotonic generation of the loopback proxy listener.
func (s *Service) MediaGeneration() uint64 {
	return s.proxy.Generation()
}
