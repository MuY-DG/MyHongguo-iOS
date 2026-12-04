package main

import (
	"context"
	"errors"
	"fmt"
	"os"
	"slices"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"douyin/internal/hg"
	"douyin/internal/media"
)

type request struct {
	Action    string
	Query     string
	Channel   string
	Filter    string
	Cursor    string
	SeriesID  string
	EpisodeID string
	CommentID string
	UserID    string
	Content   string
	Board     string
	Selected  map[string]string
	Date      string
	Quality   string
	StartMS   int64
}

type service struct {
	client hg.Service
	proxy  media.LoopbackProxy
	nextID atomic.Uint64
	routes sync.Map
}

func newService(directory string) (*service, error) {
	if err := os.MkdirAll(directory, 0700); err != nil {
		return nil, err
	}
	client, err := hg.New(hg.Config{ProfileDir: directory, Direct: true})
	if err != nil {
		return nil, err
	}
	return &service{client: client}, nil
}

func (s *service) call(ctx context.Context, r request) (any, error) {
	if err := ctx.Err(); err != nil {
		return nil, err
	}
	switch r.Action {
	case "discover":
		return s.client.Discover(ctx, r.Channel, r.Cursor)
	case "search":
		var filters []string
		if r.Filter != "" {
			filters = []string{r.Filter}
		}
		return s.client.Search(ctx, r.Query, r.Cursor, filters)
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
	default:
		return nil, errors.New("未知的 MyHongguo 操作")
	}
}

type mediaLease struct {
	ID  string
	URL string
}

func (s *service) play(ctx context.Context, episodeID, quality string) (mediaLease, error) {
	pb, err := s.client.ResolvePlayback(ctx, episodeID)
	if err != nil {
		return mediaLease{}, err
	}
	opts := media.StreamOptions{Client: s.client.MediaClient()}
	if pb.Protected {
		opts.DecryptKey, err = hg.DecodeKeyHex(pb.KeyHex)
		if err != nil {
			return mediaLease{}, err
		}
	}
	candidates := playbackCandidates(pb, quality, opts)
	lastErr := errors.New("当前剧集没有可用的播放地址")
	for i, candidate := range candidates {
		if ctx.Err() != nil {
			return mediaLease{}, ctx.Err()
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
		return mediaLease{ID: id, URL: address}, nil
	}
	return mediaLease{}, lastErr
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
			Duration: pb.Duration,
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

func (s *service) release(id string) {
	if release, ok := s.routes.LoadAndDelete(id); ok {
		release.(func())()
	}
}

func (s *service) resetMedia() {
	s.proxy.Close()
	s.client.MediaClient().CloseIdleConnections()
}
