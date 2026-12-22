# Studio profiles and delivery

## Editing

Each Studio session starts with the active deck. Undo and redo keep up to 20 draft revisions. Saving checks for competing edits and writes the layout and its rollback snapshot in one DataStore transaction. The automatically generated Mac audio page is not part of the file.

Select **Style** to change the theme, tile color, text size, background, immersive mode or grid size. Shrinking a grid drops trailing buttons. Undo before saving or restore the previous deck after saving. Animation follows the existing background preference. PNG input is scaled locally; the SVG subset accepts a `viewBox` and solid paths, not external references, scripts, fonts or embedded files. Only rasterized PNG data travels with a profile.

The VS Code, Discord and Premiere templates send named keyboard shortcuts to the focused app. They assume default key mappings. Spotify uses system media controls. The Games template uses generic keys, not a game-specific integration. OBS requires hotkeys configured and exposed by the selected agent.

## Bluetooth function keys

In a compatible [desktop agent](https://github.com/JUANES545/DeckBridgeAgent#readme), open [F1-F24.deckbridge](../app/src/test/resources/F1-F24.deckbridge), edit the pads and share the profile in Studio. On Android, select the paired HTTPS host in **Studio → Hosts → Fetch proposal**, review the two 4 × 3 pages and save. To send edits back, choose **Propose this profile** and approve the change on the computer. For file transfer, use **Profiles → Import** or export a copy.

Each direct pad stores `"kind":"key"`, a lowercase `intentId` from `deck.intent.key.f1` through `deck.intent.key.f24`, and `"payload":{}`. Function keys cannot be steps, gestures, toggles, folders or knob bindings. Preview, profile changes, physical controls and reconnects do not send them. A live tap sends a single Bluetooth keyboard press and release to the [manually selected device](../README.md#bluetooth-function-keys-f1f24). No key goes to Studio, classic LAN or Mac Bridge, even on failure. A successful Bluetooth send does not confirm that the focused app acted on the key.

F10 first sends a neutral report to wake the Bluetooth link. After 900 ms, DeckBridge checks that the original host is still connected, presses F10 once and releases it 180 ms later. During both intervals, DeckBridge rejects other function-key taps rather than queuing them. All other function keys release immediately. Closing the keyboard cancels a pending press or attempts to release a held key on the original connection.

### Identifying live pads with UI Automator

Use an uncompressed UI Automator hierarchy for `com.example.deckbridge` while the live deck is in the foreground. With a confirmed Bluetooth keyboard connection, Compose exposes these `resource-id` values without a package prefix:

- `deckbridge_hid_host_8bb6` on the deck container for a selected address ending in `8B:B6`. The four lowercase hex digits are a cross-check, not a unique device identity.
- `deckbridge_page_1`, `deckbridge_page_2`, … on the page selectors. Page numbers start at one. Check `selected="true"` and wait for the page transition to finish before reading again.
- `deckbridge_hid_f1` through `deckbridge_hid_f24` on enabled, visible direct pads on the active page. The action determines the ID, not the pad name.

Before a tap, read the tree again and require exactly one expected host and one matching clickable pad beneath it. Stop if either is missing or ambiguous. Do not infer a key from text or reuse coordinates across page or connection changes. These IDs add no remote command interface.

For F10 diagnostics, run `adb logcat -v time -s DeckBridge:I | Select-String -SimpleMatch '[F10]'` in PowerShell before tapping once. Look for `pad_down`, `pad_click`, `dispatch`, then `wake`, `down` and `release` with `sendReport=true` near 0, 900 and 1080 ms. A semantic click may skip `pad_down`. `get_report=input` means the host queried the current keyboard state. A `reject=` line identifies a failed check. These lines go only to Logcat and contain no host or profile identifiers. Android accepting the reports does not prove that the desktop received them.

## File boundary

The UTF-8 JSON file has a 1 MiB limit, `format: "deckbridge"`, `version: 1`, `name` and `deck`. The deck uses `schemaVersion: 4`, zero-based `activePageIndex`, 1–10 pages, three shared `knobs`, and optional `profileName` and `style`. Each page has 1–6 `columns` and `rows`, with one button per cell in row-major order. Omitted dimensions default to 3. The [media fixture](../app/src/test/resources/Media.deckbridge) and [image fixture](../app/src/test/resources/studio-roundtrip.deckbridge) exercise desktop interoperability.

The basic action fields are `kind`, `intentId` and `payload`. Only a text action takes a `literal` payload. Gestures (`tap`, `double`, `long`, `alternate`, `press`, `release`) can each use 1–8 steps, with `waitMs` before each step (0–5000 ms, 15000 ms total). See the [sequence example](../app/src/test/resources/studio-sequence.json). A double-tap binding defers tap recognition; a hold binding replaces the shortcut to the editor. Open Studio to edit those pads.

For `studio.app_launch`, `studio.obs_hotkey` and `studio.volume_set`, select an available action from the host catalog, save, reopen the saved gesture and explicitly approve that sequence on that host. Approval is local and temporary. A missing capability, revoked grant, host change or failed delivery stops the chain. No retries or rollback of previously executed steps.

## Transport

Android 3.0.0 (code 15) targets Agent 2.0.0 and Studio protocol v1. **Hosts → Connection details** lists current capabilities and the certificate fingerprint. On supported hosts, choose an OBS scene or change an individual audio session. Recording and streaming labels are read-only. Session identifiers stay on the host connection and are not part of exported profiles.

**Propose this profile** sends the reviewed draft to the selected computer only after confirmation. The proposal includes the shared revision. A 202 response means pending review, not approval. A conflict leaves both copies unchanged: fetch and review the current proposal before retrying. The app never automatically resends a profile.

Studio v1 uses HTTPS on the invited IPv4 address (default port 8768). It checks the certificate dates, the SHA-256 fingerprint of the DER certificate, its signature and IP SAN. Redirects and automatic action retries are disabled. Android Keystore protects the host vault outside the backup directory. The selected host persists across restarts; failure to read its state blocks delivery instead of switching to HTTP.

The foreground dashboard uses measured round-trip time and available host status. Unavailable values are not simulated. Acknowledgements must match the submitted UUID. If delivery is uncertain, check the computer before attempting another action. The test receiver only accepts `test_echo`; the test control appears only when advertised.

## Advanced controls

Use **Profiles** to save a layout by name or add a new version. The library keeps five earlier versions per name within an 8 MiB history budget. Select a previous version to preview before saving. **Replace icon pack** accepts a flat ZIP of up to 32 PNG or supported SVG files, 512 KiB per entry and 4 MiB total compressed or expanded. The normalized library is limited to 2 MiB. No files are extracted to disk.

Create a second page in the page manager, then select it as a folder destination in Studio. Links track an anchor button rather than the page number. Navigate back with the page controls. A folder replaces the pad’s existing actions. The idle and active colors are independent.

Set a tap sequence, then add an alternate sequence to switch between them after successful delivery. Press/release bindings replace tap gestures. A cancelled touch does not send a release; a press already delivered cannot be undone. Conditional steps skip unavailable or nonmatching host state. Repeats count toward both limits: 1–4 per step, 8 executions and 15 seconds of waits per gesture.
