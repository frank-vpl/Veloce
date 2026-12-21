// Real-delay measurement through a proxy outbound.
package bridge

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"net"
	"net/http"
	"net/http/httptrace"
	"sort"
	"sync"
	"sync/atomic"
	"time"

	"com.pira.veloce/core/internal/feed"
	box "github.com/sagernet/sing-box"
	"github.com/sagernet/sing-box/include"
	"github.com/sagernet/sing-box/option"
	sj "github.com/sagernet/sing/common/json"
	M "github.com/sagernet/sing/common/metadata"
)

var probes = struct {
	sync.Mutex
	seq    uint64
	active map[uint64]context.CancelFunc
}{active: map[uint64]context.CancelFunc{}}

func registerProbe(cancel context.CancelFunc) func() {
	probes.Lock()
	probes.seq++
	id := probes.seq
	probes.active[id] = cancel
	probes.Unlock()
	return func() { cancel(); probes.Lock(); delete(probes.active, id); probes.Unlock() }
}
func CancelProbes() {
	probes.Lock()
	defer probes.Unlock()
	for _, stop := range probes.active {
		stop()
	}
}
func answer(values feed.M) string { b, _ := json.Marshal(values); return string(b) }
func failed(label string) string  { return answer(feed.M{"reason": label}) }

// RealDelay measures HTTPS response time, never a TCP handshake to the gateway.
// No system proxy, TUN listener, selector, redirect or direct fallback is installed.
func RealDelay(rawNode, rawPolicy string) string {
	var p feed.Policy
	var node feed.M
	if json.Unmarshal([]byte(rawPolicy), &p) != nil || json.Unmarshal([]byte(rawNode), &node) != nil ||
		p.Validate() != nil || p.ProbeURL == "" {
		return failed("Settings")
	}
	data, e := feed.ProbeConfig(node, p)
	if e != nil {
		return failed("N/A")
	}
	total := time.Duration(4*p.ProbeTimeout+4) * time.Second
	base, cancel := context.WithTimeout(context.Background(), total)
	clear := registerProbe(cancel)
	defer clear()
	ctx := include.Context(base)
	options, e := sj.UnmarshalExtendedContext[option.Options](ctx, []byte(data))
	if e != nil {
		return failed("Config")
	}
	engine, e := box.New(box.Options{Context: ctx, Options: options})
	if e != nil {
		return failed("Config")
	}
	defer engine.Close()
	if e = engine.Start(); e != nil {
		return failed("Start failed")
	}
	proxy, ok := engine.Outbound().Outbound("probe")
	if !ok {
		endpoint, found := engine.Endpoint().Get("probe")
		if !found {
			return failed("N/A")
		}
		proxy = endpoint
	}
	transport := &http.Transport{
		DialContext: func(c context.Context, network, addr string) (net.Conn, error) {
			if network != "tcp" && network != "tcp4" && network != "tcp6" {
				return nil, errors.New("unexpected network")
			}
			return proxy.DialContext(c, "tcp", M.ParseSocksaddr(addr))
		},
		MaxIdleConnsPerHost: 1,
		MaxConnsPerHost:     1,
		DisableKeepAlives:   !p.WarmDelay,
		DisableCompression:  true,
		IdleConnTimeout:     30 * time.Second,
	}
	defer transport.CloseIdleConnections()
	client := &http.Client{Transport: transport, Timeout: time.Duration(p.ProbeTimeout) * time.Second,
		CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
	return sample(base, client, p.ProbeURL, p.WarmDelay)
}
func sample(ctx context.Context, client *http.Client, link string, warm bool) string {
	var times []int
	badStatus := false
	measure := func(reuse bool) (int, bool) {
		req, e := http.NewRequestWithContext(ctx, http.MethodHead, link, nil)
		if e != nil {
			return 0, false
		}
		req.Header.Set("Cache-Control", "no-cache, no-store")
		var reused atomic.Bool
		trace := &httptrace.ClientTrace{GotConn: func(info httptrace.GotConnInfo) { reused.Store(info.Reused) }}
		req = req.WithContext(httptrace.WithClientTrace(req.Context(), trace))
		start := time.Now()
		res, e := client.Do(req)
		if e != nil {
			return 0, false
		}
		elapsed := int((time.Since(start) + time.Millisecond - 1) / time.Millisecond)
		io.Copy(io.Discard, io.LimitReader(res.Body, 1024))
		res.Body.Close()
		if res.StatusCode != 204 {
			badStatus = true
			return 0, false
		}
		if reuse && !reused.Load() {
			return 0, false
		}
		return max(1, elapsed), true
	}
	if warm {
		if _, ok := measure(false); !ok {
			if badStatus {
				return failed("Not 204")
			}
			return failed("Failed")
		}
	}
	for i := 0; i < 3; i++ {
		if ctx.Err() != nil {
			break
		}
		if ms, ok := measure(warm); ok {
			times = append(times, ms)
		}
	}
	if len(times) == 0 {
		if badStatus {
			return failed("Not 204")
		}
		if warm {
			return failed("No reuse")
		}
		return failed("Failed")
	}
	sort.Ints(times)
	n := len(times)
	median := (times[n/2] + times[(n-1)/2] + 1) / 2
	return answer(feed.M{"median": median, "min": times[0], "max": times[n-1], "success": n})
}
