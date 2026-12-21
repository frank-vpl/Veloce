# Per-App Proxy

[Documentation](README.md) · [Back to Veloce](../README.md)

Per-app proxy (split tunneling) decides which apps use the VPN. Open
**Routing → App selection → Configure apps**.

| Mode | Behavior |
| --- | --- |
| **All** | Every eligible app uses the tunnel. Veloce itself stays outside so it can reach your provider. |
| **Exclude** | Selected apps bypass the VPN and connect directly; everything else uses the tunnel. |
| **Only** | Only the selected apps use the VPN; everything else connects directly. |

Typical uses:

- **Exclude** banking and local apps that refuse foreign IPs, while the
  rest of the phone stays protected.
- **Only** send a browser or a single app through the tunnel and keep
  everything else on your normal connection for speed.

## The app list

The list shows every launchable app with its **real icon**, name and
package name, so apps are easy to recognize. Use the search field to
find an app by name or package, tap to select or deselect, and watch the
selected counter at the top. **Clear** removes the whole selection.

Apps that were selected but later uninstalled stay listed as
"Unavailable app" so you can remove them cleanly.

## Notes

- Changes apply on the next connection; if you are connected, reconnect
  to apply a new selection.
- In **Only** mode at least one app must be selected before saving.
- Android itself decides which system components can enter a VPN; a few
  system services always stay outside.
