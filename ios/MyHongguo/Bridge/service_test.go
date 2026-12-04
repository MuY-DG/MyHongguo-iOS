package main

import (
	"bytes"
	"context"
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
	video, err := os.ReadFile("../../../testdata/silent.mp4")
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

	s := service{client: playbackService{
		client: upstream.Client(),
		playback: hg.Playback{Streams: []hg.Stream{
			{URL: upstream.URL + "/primary.mp4", BackupURL: upstream.URL + "/backup.mp4"},
		}},
	}}
	t.Cleanup(s.resetMedia)
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	lease, err := s.play(ctx, "episode", "auto")
	if err != nil {
		t.Fatal(err)
	}
	defer s.release(lease.ID)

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

	s.release(lease.ID)
	res, err = upstream.Client().Do(req)
	if err != nil {
		t.Fatal(err)
	}
	res.Body.Close()
	if res.StatusCode != http.StatusNotFound {
		t.Fatalf("released route returned HTTP %d", res.StatusCode)
	}

	// A suspended app can still have an AVPlayer holding a URL from the old listener.
	old, err := s.play(ctx, "episode", "auto")
	if err != nil {
		t.Fatal(err)
	}
	defer s.release(old.ID)
	s.resetMedia()
	if res, err := upstream.Client().Get(old.URL); err == nil {
		res.Body.Close()
		t.Fatal("old listener still accepts requests after reset")
	}

	fresh, err := s.play(ctx, "episode", "auto")
	if err != nil {
		t.Fatal(err)
	}
	defer s.release(fresh.ID)
	s.release(old.ID)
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
	s := service{} // A canceled call must not enter the upstream client.
	if _, err := s.call(ctx, request{Action: "discover"}); !errors.Is(err, context.Canceled) {
		t.Fatalf("canceled request returned %v", err)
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

func TestReleaseBeforeServiceInitializationIsSafe(t *testing.T) {
	if runtimeService.service.Load() != nil {
		t.Fatal("expected an uninitialized service")
	}
	HGReleaseMedia(nil)
}
