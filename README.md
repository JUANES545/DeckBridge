<p align="center">
  <img src="app/src/main/res/drawable-nodpi/deckbridge.png" width="116" alt="" />
</p>

# DeckBridge

Turn an Android phone into a shortcut deck for Windows or macOS. Tap a pad to pause music, switch tracks or run a keyboard shortcut. If you use a physical macropad, calibrate its keys and knobs and watch the matching controls light up on your phone.

> [!WARNING]
> **Upgrading from v2.0.0 or earlier?** DeckBridge v2.0.1 uses a new signing certificate with the same Android package ID. Android cannot install it over the old app, even through the in-app updater. **Save your configuration first**: take screenshots of your pages, shortcuts and calibration settings outside the app. Manually uninstall the old app, then install the new APK. Uninstalling deletes local app data. Expect to recreate your deck and pair your computers again. First-time installs need no extra steps.

**[Download the Android APK](https://github.com/JUANES545/DeckBridge/releases/latest)** · **[Get DeckBridge Agent for your computer](https://github.com/JUANES545/DeckBridgeAgent/releases/latest)**

## See how it works

Illustrated walkthrough, 24 seconds. This is an animation, not a screen recording.

https://github.com/user-attachments/assets/c0245fab-afc5-4aa8-a64e-263c72684ed2

## Pair your first computer

1. Install DeckBridge on Android 7.0 or later. Start [DeckBridge Agent](https://github.com/JUANES545/DeckBridgeAgent) on your computer.
2. Connect both devices to the same trusted local network. On your phone, open the computer connection screen and scan the QR code from the agent. You can also use network discovery.
3. Confirm the pairing on your computer. Start playing music, then tap the play/pause pad on your phone to check the connection.

Use separate pages for different tasks. You can keep a Windows computer and a Mac paired and switch between them without rebuilding your deck.

## Connection help

**Computer missing from discovery?** Check that the agent is running and the network allows devices to reach one another. Guest Wi-Fi often isolates clients. Try the QR code if the network blocks broadcasts.

**Pair by address:** Open Settings, expand Windows PC or Mac (LAN), enter the computer name or IP and port, save the address and test the connection. A successful health check only confirms that the agent responds. Open **Pair a computer**, wait for the scan to finish and select the saved computer. The app also checks saved addresses over HTTP, even when no UDP reply arrives. Approve the pairing code on the computer.

## Touch and keyboard controls

Turn on **Settings → Button vibration** for a short pulse when you tap a button. Android touch feedback must also be enabled. Swipes and hardware shortcuts do not trigger the pulse.

Open **Keyboard & host** to calibrate keys and knobs, adjust Bluetooth keep-awake or change automatic host detection. **Diagnostics & logs** shows saved mappings and recent input.

## Studio 3.0

Use **DeckBridge Agent 2.0.0** for Studio protocol v1. OBS, the app mixer and profile sync appear only when the agent reports support. Android 3.0 uses the same signing key as v2.0.1.

Open **Settings → Studio**. Select a pad to edit it, hold and drag to swap pads, or copy one to another page. Preview never sends actions. Use **Save** to apply the draft. The physical keypad follows the first nine positions; larger grids add touch controls.

**Profiles** lets you export, share, preview and restore a `.deckbridge` file. Save a named copy before experimenting. The file contains labels, text macros and artwork, so check it before sharing. It excludes computers, pairing credentials, OS permissions and calibration. **Restore previous deck** brings the last pre-save layout into preview.

**Hosts** connects to [DeckBridge Agent](https://github.com/JUANES545/DeckBridgeAgent) over pinned HTTPS on your LAN or Tailscale. Load a Studio invitation file or QR image, or paste the invitation locally. Check the certificate fingerprint on the computer before pairing. Select the paired host to route actions to it. Return to standard connections explicitly to use the older LAN or Mac bridge paths.

To use a profile for a particular foreground app, enable active-app reporting in the agent, bring that app to the foreground and choose a saved profile under **Hosts**. Use **Fetch proposal** to review an MCP configuration. Neither fetching nor previewing it authorizes external steps.

See [Studio file format and controls](docs/studio.md) for the action limits and local approval steps.

**Pads stopped responding?** Check the active computer in Settings and refresh its connection. If the computer changed networks, run discovery again. If the agent no longer recognizes your phone, pair it again.

[Agent setup and permissions](https://github.com/JUANES545/DeckBridgeAgent#readme) · [Android development](docs/android.md) · [Changelog](CHANGELOG.md)
