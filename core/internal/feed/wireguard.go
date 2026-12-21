// WireGuard profile parsing and endpoint building.
package feed

import (
	"net"
	"net/url"
	"strings"
)

func wgINI(s string) M {
	m := M{"type": "wireguard", "tag": "WireGuard", "system": false}
	var peers []any
	var peer M
	var addresses []string
	for _, line := range strings.Split(s, "\n") {
		line = strings.TrimSpace(strings.SplitN(line, "#", 2)[0])
		if line == "" || strings.HasPrefix(line, ";") {
			continue
		}
		switch strings.ToLower(line) {
		case "[interface]":
			peer = nil
			continue
		case "[peer]":
			peer = M{}
			peers = append(peers, peer)
			continue
		}
		k, v, ok := strings.Cut(line, "=")
		if !ok {
			return nil
		}
		v = strings.TrimSpace(v)
		k = strings.ToLower(strings.TrimSpace(k))
		if peer == nil {
			switch k {
			case "privatekey":
				m["private_key"] = v
			case "address":
				addresses = append(addresses, words(v)...)
			case "mtu":
				m["mtu"] = num(v)
			case "name":
				m["tag"] = v
			case "dns", "listenport", "table", "fwmark":
			default:
				return nil
			}
		} else {
			switch k {
			case "publickey":
				peer["public_key"] = v
			case "presharedkey":
				peer["pre_shared_key"] = v
			case "persistentkeepalive":
				peer["persistent_keepalive_interval"] = num(v)
			case "allowedips":
				peer["allowed_ips"] = append(words(peer["allowed_ips"]), words(v)...)
			case "endpoint":
				h, p, e := net.SplitHostPort(v)
				if e != nil {
					return nil
				}
				peer["address"] = h
				peer["port"] = num(p)
			default:
				return nil
			}
		}
	}
	if len(addresses) == 0 || len(peers) == 0 {
		return nil
	}
	for _, p := range peers {
		a := obj(p)
		if str(a["public_key"]) == "" || !hostOK(str(a["address"])) || num(a["port"]) < 1 || len(words(a["allowed_ips"])) == 0 {
			return nil
		}
	}
	m["peers"] = peers
	m["address"] = addresses
	return m
}

func wgLink(raw string) M {
	u, e := url.Parse(raw)
	if e != nil {
		return nil
	}
	q := u.Query()
	pub := first(q.Get("publickey"), q.Get("public_key"), q.Get("publicKey"))
	ips := words(first(q.Get("address"), q.Get("ip")))
	if pub == "" || len(ips) == 0 || u.Hostname() == "" || u.Port() == "" {
		return nil
	}
	peer := M{"address": u.Hostname(), "port": num(u.Port()), "public_key": pub,
		"allowed_ips": words(first(q.Get("allowed_ips"), "0.0.0.0/0,::/0"))}
	put(peer, "pre_shared_key", first(q.Get("presharedkey"), q.Get("pre_shared_key")))
	m := M{"type": "wireguard", "tag": first(u.Fragment, "WireGuard"), "private_key": u.User.Username(),
		"address": ips, "peers": []any{peer}, "system": false}
	if n := num(q.Get("mtu")); n > 0 {
		m["mtu"] = n
	}
	return m
}
func wgClash(v M) M {
	var ips []string
	for _, field := range []string{"ip", "ipv6"} {
		if a := str(v[field]); a != "" {
			if !strings.Contains(a, "/") {
				if strings.Contains(a, ":") {
					a += "/128"
				} else {
					a += "/32"
				}
			}
			ips = append(ips, a)
		}
	}
	if len(ips) == 0 || str(v["public-key"]) == "" {
		return nil
	}
	a := M{"address": v["server"], "port": num(v["port"]), "public_key": v["public-key"],
		"allowed_ips": []string{"0.0.0.0/0", "::/0"}}
	if allowed := words(v["allowed-ips"]); len(allowed) > 0 {
		a["allowed_ips"] = allowed
	}
	put(a, "pre_shared_key", v["pre-shared-key"])
	if v["reserved"] != nil {
		a["reserved"] = v["reserved"]
	}
	m := M{"type": "wireguard", "tag": v["name"], "system": false, "private_key": v["private-key"],
		"address": ips, "peers": []any{a}}
	if mtu := num(v["mtu"]); mtu > 0 {
		m["mtu"] = mtu
	}
	return m
}

func xrayAll(v M) []M {
	var out []M
	for _, k := range []string{"vnext", "servers"} {
		for _, raw := range list(obj(v["settings"])[k]) {
			ep := obj(raw)
			users := list(ep["users"])
			if len(users) == 0 {
				users = []any{nil}
			}
			for _, user := range users {
				e := M{}
				for k, x := range ep {
					e[k] = x
				}
				if user != nil {
					e["users"] = []any{user}
				}
				out = append(out, xray(M{"protocol": v["protocol"], "streamSettings": v["streamSettings"],
					"settings": M{k: []any{e}}, "tag": v["tag"]}))
			}
		}
	}
	if len(out) == 0 {
		return []M{nil}
	}
	return out
}
