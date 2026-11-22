# Locally patched `tracelet_android`

Unlike `tracelet_ios`, this package is not vendored: it is the upstream
`tracelet_android` source plus one patch. The native SDK it depends on
(`com.ikolvi:tracelet-sdk`, a closed AAR with a Rust core) is left untouched.

## The patch

**Android 16+ Live Update for the tracking notification** (the counterpart of
the iOS Live Activity):

- `android/src/main/kotlin/com/ikolvi/tracelet/flutter/LiveUpdateNotifier.kt`
  (new): re-posts the foreground-service notification under the *same id* with
  `setRequestPromotedOngoing(true)`, a `BigTextStyle` body and a status-bar chip
  (`setShortCriticalText` with the elapsed-time segment of the
  `time · distance · speed` status line, or a chronometer when
  `notificationShowTimer` + `notificationStartedAt` are set). It returns `false`
  — and the SDK's own notification is used — below API 36, when the system or
  user disallows promotion (`canPostPromotedNotifications()`), when action
  buttons are configured, for a `-2` (min importance) priority, before the
  service has a foreground notification, or if the system's
  `hasPromotableCharacteristics` check fails.
- `TraceletHostApiImpl.updateNotification()`: tries the notifier first, then
  falls back to `sdk.updateNotification()` (also on any exception).
- `android/build.gradle`: `androidx.core:core-ktx:1.18.0` (the SDK's own copy is
  an `implementation` dependency and not on this module's compile classpath).
- `android/src/main/AndroidManifest.xml`: `POST_PROMOTED_NOTIFICATIONS`.
- Test: `LiveUpdateNotifierTest` (the promotion rules and the chip text).

No Dart, Pigeon or SDK change: the host app drives it with the existing
`ForegroundServiceConfig` title/text and `Tracelet.updateNotification()`, from
the UI isolate or the headless task alike.

## Wiring in the host app

`tracelet_android` comes in transitively from pub.dev, so the app needs its own
`dependency_overrides` entry pointing at this fork, as it already has for
`tracelet` and `tracelet_ios`.

## Upgrading

When bumping the Tracelet version, diff this directory against the previous
published `tracelet_android` to see the patch, copy the new published package
over it, and re-apply. Check upstream's changelog first: if the SDK learns to
request promotion itself, drop the patch.
