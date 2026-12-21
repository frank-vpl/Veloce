// JSON schema helpers for core configuration.
package bridge

import (
	"context"
	"encoding/json"
	"errors"
	"strings"

	"com.pira.veloce/core/internal/feed"
	lb "github.com/sagernet/sing-box/experimental/libbox"
	"github.com/sagernet/sing-box/include"
	"github.com/sagernet/sing-box/option"
	sj "github.com/sagernet/sing/common/json"
)

func CoreVersion() string { return lb.Version() }

func validateNodes(r *feed.Result) error {
	ctx := include.Context(context.Background())
	valid := r.Nodes[:0]
	for _, n := range r.Nodes {
		// Only parse, never start connections, during bulk import.
		p := feed.Policy{DNS: "https://1.1.1.1/dns-query", Bootstrap: "1.1.1.1", MTU: 1500, Stack: "system", Iran: "off"}
		raw, e := feed.Build(n.Out, p, "")
		if e == nil {
			_, e = sj.UnmarshalExtendedContext[option.Options](ctx, []byte(raw))
		}
		if e == nil {
			valid = append(valid, n)
		} else {
			r.Skipped++
		}
	}
	r.Nodes = valid
	if len(valid) == 0 {
		return errors.New("no compatible servers for this build")
	}
	return nil
}
func ConfigSchema() (string, error) {
	doc, e := lb.GenerateConfigSchema()
	if e != nil {
		return "", e
	}
	return doc.Value, nil
}

func ManualNode(text, kind, title string) (string, error) {
	bad := errors.New("invalid or unsupported configuration")
	if len(text) > feed.MaxBytes {
		return "", bad
	}
	var v feed.M
	if json.Unmarshal([]byte(strings.TrimSpace(text)), &v) != nil {
		return "", bad
	}
	n, e := feed.Native(v, kind, title)
	if e != nil {
		return "", e
	}
	p := feed.Policy{DNS: "https://1.1.1.1/dns-query", Bootstrap: "1.1.1.1", MTU: 1500, Stack: "system", Iran: "off"}
	raw, e := feed.Build(n.Out, p, "")
	if e != nil {
		return "", bad
	}
	ctx := include.Context(context.Background())
	if _, e = sj.UnmarshalExtendedContext[option.Options](ctx, []byte(raw)); e != nil {
		return "", bad
	}
	// CheckConfig constructs the service without opening the Android TUN.
	if e = lb.CheckConfig(raw); e != nil {
		return "", bad
	}
	data, e := json.Marshal(n)
	return string(data), e
}
