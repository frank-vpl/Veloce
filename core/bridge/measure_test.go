package bridge

import (
    "context"
    "encoding/json"
    "net/http"
    "net/http/httptest"
    "sync/atomic"
    "testing"
)

func TestSamples(t *testing.T) {
    for _,warm:=range []bool{false,true} {
        var count atomic.Int32
        s:=httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter,r *http.Request){
            count.Add(1)
            if r.Method!="HEAD"{t.Error("wrong verb")}
            w.WriteHeader(http.StatusNoContent)
        }))
        client:=s.Client()
        client.Transport.(*http.Transport).DisableKeepAlives=!warm
        raw:=sample(context.Background(),client,s.URL,warm)
        s.Close()
        var got struct{Median,Success int}
        if json.Unmarshal([]byte(raw),&got)!=nil ||got.Median<1 || got.Success!=3 {t.Error(raw)}
        want:=int32(3);if warm{want=4}
        if count.Load()!=want{t.Errorf("want %d requests",want)}
    }
}
func TestCaptivePortal(t *testing.T){
    s:=httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter,r *http.Request){w.WriteHeader(200)}))
    defer s.Close()
    if sample(context.Background(),s.Client(),s.URL,false)!=failed("Not 204"){t.Fatal("wrong status counted as success")}
}
