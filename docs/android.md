# Android development

Use JDK 17, Android SDK Platform 36.1 and the checked-in Gradle wrapper. The `:app` module requires Android 7.0 (API 24) or later and targets API 36.

```sh
./gradlew :app:test :app:lintDebug :app:assembleDebug
```

On Windows, use `.\gradlew.bat` instead of `./gradlew`. The debug APK is in `app/build/outputs/apk/debug/`. [Android CI](../.github/workflows/android.yml) runs the JVM suite (`testDebugUnitTest`), debug lint and the debug build. Hardware calibration, camera pairing and desktop actions require physical devices.

On pushes, CI also builds `:app:assembleRelease` and stores the `unsigned-release` artifact for signing. Never distribute the unsigned APK. Use the original release key and verify the signer against the previous release before publishing.

For release signing with Gradle, follow [`keystore.properties.example`](../keystore.properties.example). Keep `keystore.properties` and `keystore/` out of Git. Debug builds do not need release credentials.

## Action delivery

`DeckBridgeApplication` wires the Windows and Mac clients independently. `DeckBridgeRepositoryImpl` stores layouts and legacy host preferences in DataStore. `PlatformActionResolver` translates a pad or knob action for the selected computer. `StudioHosts` handles [Studio v1](studio.md) over pinned HTTPS. Only the explicitly selected standard route uses `HostDeliveryRouter` for classic LAN or the Mac bridge.

On a trusted LAN, discovery uses UDP port `8766`. The [desktop agent](https://github.com/JUANES545/DeckBridgeAgent#readme) listens for HTTP health checks, pairing and actions on port `8765` by default. Pairing authenticates the phone but does not encrypt HTTP traffic. Keep these ports off the public internet.

After three consecutive network failures, the app pauses LAN actions for that computer for 30 seconds. The next action can probe the connection. An HTTP response confirms reachability and clears the pause, even if the agent rejected the request. Rejected actions still show an error. The app does not retry or replay actions.
