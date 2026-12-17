# Studio profiles and delivery

## Editing

Each Studio session starts with the active deck. Undo and redo keep up to 20 draft revisions. Saving checks for competing edits and writes the layout and its rollback snapshot in one DataStore transaction. The automatically generated Mac audio page is not part of the file.

Select **Style** to change the theme, tile color, text size, background, immersive mode or grid size. Shrinking a grid drops trailing buttons. Undo before saving or restore the previous deck after saving. Animation follows the existing background preference. PNG input is scaled locally; the SVG subset accepts a `viewBox` and solid paths, not external references, scripts, fonts or embedded files. Only rasterized PNG data travels with a profile.

The VS Code, Discord and Premiere templates send named keyboard shortcuts to the focused app. They assume default key mappings. Spotify uses system media controls. The Games template uses generic keys, not a game-specific integration. OBS requires hotkeys configured and exposed by the selected agent.

## File boundary

The UTF-8 JSON file has a 1 MiB limit, `format: "deckbridge"`, `version: 1`, `name` and `deck`. The deck uses `schemaVersion: 4`, zero-based `activePageIndex`, 1–10 pages, three shared `knobs`, and optional `profileName` and `style`. Each page has 1–6 `columns` and `rows`, with one button per cell in row-major order. Omitted dimensions default to 3. The [media fixture](../app/src/test/resources/Media.deckbridge) and [image fixture](../app/src/test/resources/studio-roundtrip.deckbridge) exercise desktop interoperability.

The basic action fields are `kind`, `intentId` and `payload`. Only a text action takes a `literal` payload. Gestures (`tap`, `double`, `long`) can each use 1–8 steps, with `waitMs` before each step (0–5000 ms, 15000 ms total). See the [sequence example](../app/src/test/resources/studio-sequence.json). A double-tap binding defers tap recognition; a hold binding replaces the shortcut to the editor. Open Studio to edit those pads.

For `studio.app_launch`, `studio.obs_hotkey` and `studio.volume_set`, select an available action from the host catalog, save, reopen the saved gesture and explicitly approve that sequence on that host. Approval is local and temporary. A missing capability, revoked grant, host change or failed delivery stops the chain. No retries or rollback of previously executed steps.

## Transport

Studio v1 uses HTTPS on the invited IPv4 address (default port 8768). It checks the certificate dates, the SHA-256 fingerprint of the DER certificate, its signature and IP SAN. Redirects and automatic action retries are disabled. Android Keystore protects the host vault outside the backup directory. The selected host persists across restarts; failure to read its state blocks delivery instead of switching to HTTP.

The foreground dashboard uses measured round-trip time and available host status. Unavailable values are not simulated. Acknowledgements must match the submitted UUID. If delivery is uncertain, check the computer before attempting another action. The test receiver only accepts `test_echo`; the test control appears only when advertised.
