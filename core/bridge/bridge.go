// JNI bridge between Android and the sing-box core.
package bridge

import (
	"encoding/json"
	"errors"
	"os"
	"path/filepath"
	"sync"

	"com.pira.veloce/core/internal/feed"
	lb "github.com/sagernet/sing-box/experimental/libbox"
)

// Device is the narrow JNI boundary. Android retains ownership of its TUN.
// libbox duplicates this descriptor internally before attaching the stack.
type Device interface {
	Establish() int32
	Shield(fd int32) bool
	Networks() string
}

func ParseFeed(body string) (string, error) {
	r, e := feed.Parse(body)
	if e != nil {
		return "", e
	}
	// Validate with the exact registry compiled into this AAR before saving.
	if e = validateNodes(&r); e != nil {
		return "", e
	}
	b, e := json.Marshal(r)
	return string(b), e
}
func ValidatePolicy(raw string) error {
	var p feed.Policy
	if e := json.Unmarshal([]byte(raw), &p); e != nil {
		return e
	}
	return p.Validate()
}

var state struct {
	sync.Mutex
	server  *lb.CommandServer
	adapter *platform
	ready   bool
}

func Initialize(home string) error {
	state.Lock()
	defer state.Unlock()
	if !state.ready {
		temp := filepath.Join(home, "tmp")
		if e := os.MkdirAll(temp, 0700); e != nil {
			return e
		}
		if e := lb.Setup(&lb.SetupOptions{BasePath: home, WorkingPath: home, TempPath: temp,
			FixAndroidStack: true, LogMaxLines: 128}); e != nil {
			return e
		}
		state.ready = true
	}
	return nil
}
func Start(device Device, home, rawNode, rawPolicy string) error {
	if err := Initialize(home); err != nil {
		return err
	}
	state.Lock()
	defer state.Unlock()
	if state.server != nil {
		return errors.New("already running")
	}
	var o feed.M
	var p feed.Policy
	if e := json.Unmarshal([]byte(rawNode), &o); e != nil {
		return e
	}
	if e := json.Unmarshal([]byte(rawPolicy), &p); e != nil {
		return e
	}
	config, e := feed.Build(o, p, home)
	if e != nil {
		return e
	}
	a := &platform{device: device}
	s, e := lb.NewCommandServer(a, a)
	if e != nil {
		return e
	}
	if e = s.Start(); e != nil {
		s.Close()
		return e
	}
	if e = s.StartOrReloadService(config, &lb.OverrideOptions{}); e != nil {
		_ = s.CloseService()
		s.Close()
		return e
	}
	state.server = s
	state.adapter = a
	return nil
}
func Stop() {
	state.Lock()
	defer state.Unlock()
	if s := state.server; s != nil {
		_ = s.CloseService()
		s.Close()
		state.server = nil
		state.adapter = nil
	}
}
func NetworkChanged() {
	state.Lock()
	defer state.Unlock()
	if a := state.adapter; a != nil {
		a.refresh()
	}
}

type platform struct {
	device   Device
	mu       sync.Mutex
	listener lb.InterfaceUpdateListener
}
type link struct {
	Name                    string
	Index, MTU              int32
	Addresses, DNS, Gateway []string
	Metered                 bool
	Transport               string
}
type stringsIter struct{ values []string }

func (s *stringsIter) Len() int32    { return int32(len(s.values)) }
func (s *stringsIter) HasNext() bool { return len(s.values) != 0 }
func (s *stringsIter) Next() string  { x := s.values[0]; s.values = s.values[1:]; return x }

type networksIter struct{ values []*lb.NetworkInterface }

func (s *networksIter) HasNext() bool { return len(s.values) != 0 }
func (s *networksIter) Next() *lb.NetworkInterface {
	x := s.values[0]
	s.values = s.values[1:]
	return x
}

func (a *platform) snapshot() []link {
	var links []link
	if json.Unmarshal([]byte(a.device.Networks()), &links) != nil {
		return nil
	}
	return links
}
func (a *platform) refresh() {
	a.mu.Lock()
	l := a.listener
	a.mu.Unlock()
	if l == nil {
		return
	}
	links := a.snapshot()
	if len(links) == 0 {
		l.UpdateDefaultInterface("", -1, false, false)
		return
	}
	x := links[0]
	l.UpdateDefaultInterface(x.Name, x.Index, x.Metered, false)
}
func (a *platform) StartDefaultInterfaceMonitor(l lb.InterfaceUpdateListener) error {
	a.mu.Lock()
	a.listener = l
	a.mu.Unlock()
	a.refresh()
	return nil
}
func (a *platform) CloseDefaultInterfaceMonitor(lb.InterfaceUpdateListener) error {
	a.mu.Lock()
	a.listener = nil
	a.mu.Unlock()
	return nil
}
func (a *platform) GetInterfaces() (lb.NetworkInterfaceIterator, error) {
	result := &networksIter{}
	for _, v := range a.snapshot() {
		typ := lb.InterfaceTypeOther
		switch v.Transport {
		case "wifi":
			typ = lb.InterfaceTypeWIFI
		case "cell":
			typ = lb.InterfaceTypeCellular
		case "ethernet":
			typ = lb.InterfaceTypeEthernet
		}
		it := &lb.NetworkInterface{Name: v.Name, Index: v.Index, MTU: v.MTU, Type: typ, Flags: 0x1043,
			Addresses: &stringsIter{v.Addresses}, DNSServer: &stringsIter{v.DNS},
			Gateway: &stringsIter{v.Gateway}, Metered: v.Metered}
		result.values = append(result.values, it)
	}
	return result, nil
}
func (a *platform) UsePlatformAutoDetectInterfaceControl() bool { return true }
func (a *platform) AutoDetectInterfaceControl(fd int32) error {
	if !a.device.Shield(fd) {
		return errors.New("socket protection refused")
	}
	return nil
}
func (a *platform) OpenTun(lb.TunOptions) (int32, error) {
	fd := a.device.Establish()
	if fd < 0 {
		return -1, errors.New("tunnel unavailable")
	}
	return fd, nil
}

var unsupported = errors.New("unavailable on this device")

func (*platform) LocalDNSTransport() lb.LocalDNSTransport { return nil }
func (*platform) FindConnectionOwner(int32, string, int32, string, int32) (*lb.ConnectionOwner, error) {
	return nil, unsupported
}
func (*platform) UnderNetworkExtension() bool                          { return false }
func (*platform) UnderAppStore() bool                                  { return false }
func (*platform) IncludeAllNetworks() bool                             { return false }
func (*platform) ReadWIFIState() *lb.WIFIState                         { return nil }
func (*platform) ClearDNSCache()                                       {}
func (*platform) SendNotification(*lb.Notification) error              { return unsupported }
func (*platform) CancelNotification(string, int32) error               { return unsupported }
func (*platform) StartNeighborMonitor(lb.NeighborUpdateListener) error { return unsupported }
func (*platform) CloseNeighborMonitor(lb.NeighborUpdateListener) error { return nil }
func (*platform) RegisterMyInterface(string)                           {}
func (*platform) UsePlatformShell() bool                               { return false }
func (*platform) CheckPlatformShell() error                            { return unsupported }
func (*platform) OpenShellSession(*lb.PlatformUser, string, lb.StringIterator, string, int32, int32) (lb.ShellSession, error) {
	return nil, unsupported
}
func (*platform) LookupUser(string) (*lb.PlatformUser, error)              { return nil, unsupported }
func (*platform) LookupSFTPServer() (string, error)                        { return "", unsupported }
func (*platform) ReadSystemSSHHostKey() (string, error)                    { return "", unsupported }
func (*platform) TailscaleHostname() string                                { return "" }
func (*platform) UsePlatformBridge() bool                                  { return false }
func (*platform) CreateBridge(*lb.BridgeOptions) (lb.BridgeSession, error) { return nil, unsupported }
func (*platform) ServiceStop() error                                       { return unsupported }
func (*platform) ServiceReload() error                                     { return unsupported }
func (*platform) GetSystemProxyStatus() (*lb.SystemProxyStatus, error) {
	return &lb.SystemProxyStatus{}, nil
}
func (*platform) SetSystemProxyEnabled(bool) error { return unsupported }
func (*platform) TriggerNativeCrash() error        { return unsupported }
func (*platform) WriteDebugMessage(string)         {}
func (*platform) ConnectSSHAgent() (int32, error)  { return -1, unsupported }

var _ lb.PlatformInterface = (*platform)(nil)
var _ lb.CommandServerHandler = (*platform)(nil)
