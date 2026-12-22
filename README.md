<p align="center">
  <img src="app/src/main/res/drawable-nodpi/deckbridge.png" width="116" alt="" />
</p>

# DeckBridge

Turn an Android phone into a shortcut deck for Windows or macOS. Tap a pad to pause music, switch tracks or run a keyboard shortcut. If you use a physical macropad, calibrate its keys and knobs and watch the matching controls light up on your phone.

**[Download the Android APK](https://github.com/JUANES545/DeckBridge/releases/latest)** · **[Get DeckBridge Agent for your computer](https://github.com/JUANES545/DeckBridgeAgent/releases/latest)**

## See how it works

Illustrated walkthrough, 24 seconds. This is an animation, not a screen recording.

https://github.com/user-attachments/assets/c0245fab-afc5-4aa8-a64e-263c72684ed2

## Pair your first computer

1. Install DeckBridge on Android 7.0 or later. Download and run [DeckBridge Agent](https://github.com/JUANES545/DeckBridgeAgent/releases/latest) on your computer.
2. In the agent, open **Studio**, select **Activar HTTPS** and confirm your computer’s private LAN or Tailscale IPv4 address. Choose **Vincular** to create an invitation. Your phone must be able to reach that address on TCP port `8768`.
3. On Android, choose **Pair with Studio (HTTPS)** in the guide or Settings. If you already have saved computers, choose **Pair a computer** below the list. Scan the Studio QR with the camera, choose a private QR image or invitation file, or paste the invitation locally. Verify the address and certificate fingerprint against the computer before pairing. The invitation expires after two minutes. Do not share it.
4. Select the paired address and check for a measured response time. Studio pairing is separate from classic LAN. The app will not switch to HTTP automatically.

Use separate pages for different tasks. You can keep a Windows computer and a Mac paired and switch between them without rebuilding your deck.

**Settings → Replay setup guide** reopens the guide without clearing profiles, calibration or pairings. Only the live scanner asks for camera access. Bluetooth access is optional under **Keyboard & host** for battery, keep-awake and function keys.

If the certificate date is invalid, check both clocks and time zones. After a network failure, Studio waits 1, 2, 4, 8 and then 10 seconds between HTTPS status attempts while the app is visible. A successful check resets the delay. **Check HTTPS connection** retries the status request, not the last action. For a revoked link, forget the saved address and create a new invitation.

## Classic LAN connection help

For legacy pairing, enable classic LAN (HTTP) on the computer if your agent supports it. Use this mode only on a trusted network. If Studio is active on Android, explicitly return to standard connections under **Studio → Hosts** first.

**Computer missing from discovery?** Check that the agent is running and the network allows devices to reach one another. Guest Wi-Fi often isolates clients. Try the QR code if the network blocks broadcasts.

**Pair by address:** Open Settings, expand Windows PC or Mac (LAN), enter the computer name or IP and port, save the address and test the connection. A successful health check only confirms that the agent responds. Open **Classic LAN (HTTP)**, wait for the scan to finish and select the saved computer. The app also checks saved addresses over HTTP, even when no UDP reply arrives. Approve the pairing code on the computer.

## Touch and keyboard controls

Turn on **Settings → Button vibration** for a short pulse when you tap a button. Android touch feedback must also be enabled. Swipes and hardware shortcuts do not trigger the pulse.

Open **Keyboard & host** to calibrate keys and knobs, adjust Bluetooth keep-awake or change automatic host detection. **Diagnostics & logs** shows saved mappings and recent input.

### Bluetooth function keys (F1–F24)

Off by default. You need Android 9 or later and a phone that supports Bluetooth HID Device. The computer receives keyboard input directly from your phone, without a network connection or desktop agent.

1. In **Settings → Keyboard & host**, turn on **Bluetooth function keys (F1–F24)**. Allow Nearby devices access if prompted.
2. If the computer is not paired, choose **Make phone visible for 2 minutes**, confirm the Android prompt and add the phone from your computer’s Bluetooth settings. Check the pairing code on both devices. Refresh the list in DeckBridge and select your computer. Wait for **Bluetooth keyboard connected**.
3. Hold a pad and choose **Single key**, or select a pad in **Studio → Edit → Tap** with sequences off. Choose F1–F24 and save. You can also import the [two-page function key deck](app/src/test/resources/F1-F24.deckbridge) in **Studio → Profiles**.
4. Focus the target app on your computer and tap a pad on the live deck. Some apps do not bind F13–F24 by default.

Studio can [exchange profiles](docs/studio.md#bluetooth-function-keys) with the computer. Importing a profile never enables Bluetooth or selects a host. The Bluetooth destination is independent of the Studio or LAN host. Leaving the app disconnects the keyboard. Select your computer again when you return. If registration fails, close any other Bluetooth HID app and refresh.

## In-app updates

Open **Settings → Updates → Check for updates** to check GitHub again, including a version you dismissed. If Android asks for permission to install apps from this source, grant it and return to DeckBridge. Tap **Update** to download, then **Install** to open the Android installer. Returning from Settings never starts a download or installation by itself.

DeckBridge downloads the APK over HTTPS to its private cache and checks the size and SHA-256 digest against the GitHub release before offering **Install**. Use **Cancel** to stop a transfer or **Retry** after a network error. No storage permission is needed.

## Studio 3.0

OBS, the app mixer and profile sync appear only when DeckBridge Agent reports support.

Open **Settings → Studio**. Select a pad to edit it, hold and drag to swap pads, or copy one to another page. Preview never sends actions. Use **Save** to apply the draft. The physical keypad follows the first nine positions; larger grids add touch controls.

Choose **Edit → Add button** to select an unused slot or grow the current grid. The new button does nothing until you assign an action. A full 6 × 6 grid starts a new page if the deck has fewer than ten pages. Undo and redo include the grid change.

**Profiles** lets you export, share, preview and restore a `.deckbridge` file. Save a named copy before experimenting. The file contains labels, text macros and artwork, so check it before sharing. It excludes computers, pairing credentials, OS permissions and calibration. **Restore previous deck** brings the last pre-save layout into preview.

**Hosts** connects over pinned HTTPS. See the [desktop setup guide](https://github.com/JUANES545/DeckBridgeAgent#readme) for local permissions, OBS and profile sharing.

To use a profile for a particular foreground app, enable active-app reporting in the agent, bring that app to the foreground and choose a saved profile under **Hosts**. Use **Fetch proposal** to review an MCP configuration. Neither fetching nor previewing it authorizes external steps.

See [Studio file format and controls](docs/studio.md) for the action limits and local approval steps.

**Pads stopped responding?** Check the active computer in Settings and refresh its connection. If the computer changed networks, run discovery again. If the agent no longer recognizes your phone, pair it again.

[Agent setup and permissions](https://github.com/JUANES545/DeckBridgeAgent#readme) · [Android development](docs/android.md) · [Changelog](CHANGELOG.md)
