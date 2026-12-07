# Bluetooth Transfer Unlock

[中文](README.md) | English

> [!WARNING]
> **Note: the author only knows a little about Android and supplied the ideas — every change in this repository is AI-generated. Review the code before using it, because these hooks touch the system Bluetooth stack and can cause irreversible damage.**

A LSPosed module on the modern libxposed API (102) that lifts Android's Bluetooth transfer type restrictions:

| Feature | In one line | Scope it needs |
| :- | :- | :- |
| Lift the receive type restriction | the receiving side no longer refuses any file type by the MIME accept-list | `com.android.bluetooth` |
| Lift the send type restriction and show Bluetooth in the share sheet | the sending side no longer breaks on a missing / unknown type; and Bluetooth appears in **every** app's share sheet | `com.android.bluetooth` + `system` |
| Always discoverable | asserted as soon as Bluetooth is on — no pairing screen, no timeout downgrade | `com.android.bluetooth` |

> **Risk:** "always discoverable" leaves the device scannable whenever Bluetooth is on (switch Bluetooth off when you don't want to be found); the share-sheet half is a global system_server hook that affects every share sheet on the device.

## Enabling

1. Enable the module in LSPosed;
2. Tick the scopes (third column above; everything needs both `com.android.bluetooth` and `system`);
3. Restart: receive / send / discoverable only need the Bluetooth process restarted; **the share sheet needs a full reboot** — system_server does not reload the module when the Bluetooth process restarts;
4. Open the app and turn on the switches you want. They apply immediately and default to all OFF.

## Building

JDK 17 + Gradle 9.3.1 (wrapper included) + AGP 9.1.0.

```bash
JAVA_HOME="<path to your JDK 17>" ./gradlew :app:assembleRelease
```

## What gets hooked

Classes are looked up from a candidate list and methods matched by *name + parameter shape*; anything missing is skipped silently with a WARN rather than crashing the host process. Verified targets, Android 9-16:

- **Receive**: every type-matching method in `opp.Constants` shaped like `(String, String[]|String|List)` returns `true`; `BluetoothOppObexServerSession.onPut` opens a per-thread relaxation window in which an unresolvable extension becomes `application/octet-stream`; `deoptimize()` counters inlining.
- **Send**: `BluetoothOppLauncherActivity.onCreate/onNewIntent` fills in a type when `EXTRA_STREAM` is present but the type is missing or `*/*` (`ContentResolver.getType` → extension → `application/octet-stream`); `generateFileInfo` / `saveSendingFileInfo` substitute only parameters **declared `String` that are actually `null`**.
- **Discoverable**: every `set*DiscoverableTimeout*` overload is clamped to 0; `setScanMode*` zeroes the trailing duration while in discoverable mode and records the encoding per layer; `AdapterService#onCreate` captures the service instance (and its `AdapterProperties`), after which each enable callback, property change and 5 s watchdog reads the live scan mode and, whenever it is not discoverable, re-asserts once through a ladder — public `BluetoothAdapter` → `AdapterService` → `AdapterProperties` — all three via `invokeOriginal`.
  **The Android 9-12 trap**: `AdapterProperties#setScanMode(int)` receives the **post-**`convertScanModeToHal` HAL value 2, not the framework value 23. Write 23 and the request vanishes silently while the live mode stays at 21. So the module never guesses the encoding — each layer only uses a value that method actually received.
- **Share sheet**: the sheet's candidates come from the sharing app calling `queryIntentActivities(ACTION_SEND, type)`, and the system Bluetooth APK's manifest does not list `application/vnd.android.package-archive` (file managers that "see" Bluetooth declare the APK as `application/zip`). A manifest can't be rewritten, so the resolution result is changed instead: one Bluetooth entry is appended to the `ACTION_SEND(_MULTIPLE)` list inside system_server. The entry is not a hand-rolled `ResolveInfo` — the same method is called again with the type forced to `application/zip` through `getInvoker(...).setType(ORIGIN)` and the real object from that result is reused (genuine label, icon, `filter`, match flags). Candidate classes are polled (`IPackageManagerBase` → `PackageManagerService` → variants, since Android 13+ declares it on the former and 9-12 on the latter); results are cached per user ID for 10 s; nothing is added when Bluetooth is already listed; and nothing is added while Bluetooth is off (the activity is disabled) or on any failure.

## Diagnostics

```bash
adb logcat | grep BTUnlock   # not -s BTUnlock: LSPosed re-emits module output under its own tag, only the text carries BTUnlock
adb shell setprop log.tag.BTUnlock VERBOSE   # set this before the target process starts
```

- `[com.android.bluetooth] hooks installed: receive=N, send=N, discoverable=N` and `[system_server] hooks installed: share-sheet=M` — these two lines say what got installed and how many.
- Bluetooth missing from the sheet: no `[system_server]` line at all → the scope lacks `system` (tick it, full reboot); that line present but `share-sheet=0` with `no hookable queryIntentActivities …` → this ROM moved the method; extend the candidates from the class and method names in the WARN.
- Not discoverable: after a boot there should be one `discoverable: N through … is what this ROM takes for discoverable` line — that is the probe confirming the encoding. If `asserted mode …` keeps repeating with one `discoverable: no encoding reached the stack …` per minute → none of the three layers moved the live mode to discoverable, so this ROM renamed or reshaped its setters; extend the candidates from the class and method names in the log.
- A switch turns but nothing happens: when the switch flips fine but the feature does not work, check that the scope is really ticked; with the scope unticked the switch cannot even flip (it raises a toast).
- system_server logs are evicted from `logcat` quickly; on a rooted device use `grep bluetoothtransferunlock /data/adb/lspd/log/*modules*.log`.

## Known limitations

1. When the sharing app supplies no type, the fill-in happens only inside the Bluetooth process; the Bluetooth row in the sheet comes from the share-sheet hook and runs the fill-in only after you tap it.
2. No Bluetooth row while Bluetooth is off (the activity itself is disabled) — by design, not a bug. Custom sheets with their own hard-coded list that never query the resolver will also miss it.
3. "Always discoverable" depends on the Bluetooth process being alive: up to 5 s of gap on restart. If a ROM renames all three setter layers, only the timeout clamp remains (back to "visit the pairing screen once first").
4. The settings live only in LSPosed's remote preferences, so **switching frameworks, reinstalling LSPosed, or clearing LSPosed data resets all switches to OFF.** Just turn them back on.
5. The `system` token was verified on LSPosed 2.1.1 only.
6. Real-device testing covers one Android 10 and one Android 16 phone; Android 11-15 relies on the same shape matching derived from AOSP source and is not individually verified.
