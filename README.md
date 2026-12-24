# NotifyControl

An Android app that gives you finer control over other apps' notifications than the system allows. Instead of muting a noisy group chat entirely, you can limit it to one ping per interval, mute a single person inside a group, or exempt someone from a broader rule.

> **Android only.** iOS does not let third-party apps read or modify other apps' notifications, so this idea is not possible there without a jailbreak.

<!-- Add 2-3 screenshots here: the rule list, the Add Rule dialog, and a silent copy/summary in the shade -->
<!-- ![Rule list](docs/rule-list.png) -->

## What it does

Each rule targets a notification source and applies one of three actions:

| Action | Behavior |
|---|---|
| **Mute** | Cancels matching notifications, for a chosen duration or forever |
| **Throttle** | Lets one notification through per interval and handles the rest (see below) |
| **Allow** | Exempts a source from broader rules, for a chosen duration or forever |

**Throttle has two overflow modes:**

- **Drop** keeps the first notification visible as a *silent copy* and cancels the rest. If you swipe the copy away, the app stays quiet until the interval ends. If you tap it, or read the chat, the next message passes through normally.
- **Summarize** cancels the extras and shows one quiet summary notification ("3 more from WhatsApp") that updates its count.

**Rules can target:**

- a whole app
- a specific conversation (for example, one group chat)
- a specific sender, either everywhere in the app or only inside one conversation

When several rules match a notification, the **most specific rule wins**. For example, "ALLOW John" beats "MUTE this group chat", which beats "THROTTLE WhatsApp". Mute and Allow rules can have timers, and turning an expired rule back on restarts its timer or throttle interval.

### Other features

- Pickers for apps, conversations, and senders, with search, so you never type package names or IDs
- Edit and delete rules, with a confirmation before deleting
- Live updates: changing a rule takes effect immediately, with no restart
- First-run onboarding that guides the user through the notification access and notification permission setup
- App icons and readable labels throughout the rule list

## How it works

```mermaid
flowchart TD
    A[Notification posted by any app] --> B[NotificationListenerService]
    B --> C{Guards: own app, ongoing,<br/>progress, no title}
    C -- skip --> Z[Leave untouched]
    C -- pass --> D[extractInfo: app, conversation, sender]
    D --> E[Record in seenSources for the pickers]
    E --> F[Filter rules: enabled, not expired, matching]
    F --> G{Highest specificity}
    G -- none or Allow --> Z
    G -- Mute --> H[cancelNotification]
    G -- Throttle --> I{Window open?}
    I -- yes --> J[Allow, start window, save snapshot]
    I -- no --> K[Drop with silent copy, or summarize]
```

### Architecture

| File | Responsibility |
|---|---|
| `NotificationListener.kt` | The listener service: guards, rule lookup, throttle state, silent copies, summaries |
| `Extractor.kt` | `extractInfo()`, which turns a raw notification into a `NotifInfo` (app, conversation, sender), plus the installed-apps and app-icon lookups used by the UI |
| `Rule.kt` | The `Rule` entity, its validation, `specificity()`, `matches()`, and `NotifInfo` |
| `RuleDao.kt`, `SeenSourceDao.kt` | Room queries, exposed as `Flow`s where the UI needs live data |
| `SeenSource.kt` | Remembers conversations and senders that have been seen, to feed the pickers |
| `AppDatabase.kt` | Room database, singleton, and migrations |
| `RuleListScreen.kt` | The Jetpack Compose UI: list, dialogs, setup banners |

### Design decisions worth explaining

- **Rule precedence is computed, not stored.** Specificity is derived from which scope fields are set (sender = 8, conversation = 4, channel = 2, using powers of two so a higher level always outranks any combination of lower ones). Storing it would create a second copy of the same fact that could drift.
- **One rule per source.** A derived `scopeKey` column with a unique index enforces this, because SQLite treats `NULL`s as distinct in unique indexes.
- **Invalid rules cannot exist.** The `Rule` constructor validates its own fields, so every code path, including rows loaded by Room, is checked in one place.
- **The listener never waits on disk.** Rules are collected from a `Flow` into an in-memory list, and the notification callback only reads that list.
- **Pure matching logic.** `specificity()` and `matches()` depend on nothing from Android, so they can be unit tested on the JVM.
- **Schema changes are migrations, not wipes.** The database has gone through two versions with tested migrations, and the exported schema JSON is checked in.
- **Nothing is sent anywhere.** The app has no network access.

## Setup

### Install the APK

**Requirements:** An Android 8.0 (API 26) or newer phone.

1. Download the latest `NotifyControl.apk` from the [Releases](../../releases) page, on the phone you want to install it on.
2. Tap the downloaded file. Android will ask you to allow installs from unknown apps for the app you opened it from (your browser or Files app). Allow it once.
3. If Google Play Protect warns about an unknown developer, choose **Install anyway**. The app isn't on the Play Store, so this warning is expected.
4. Open NotifyControl and allow notifications when prompted (Android 13+).
5. Tap **Open Settings** in the banner and turn on **NotifyControl** under notification access.
6. Tap **Add Rule**, choose an app, and set up your first rule.

### If notification access is greyed out

Because the app was installed from a file instead of the Play Store, Android may treat notification access as a restricted setting. To unlock it:

1. Open **Settings > Apps > NotifyControl**.
2. Tap the **three-dot menu** in the top corner.
3. Choose **Allow restricted settings** and confirm with your PIN or fingerprint.
4. Go back and turn on notification access again.

The menu item is only shown when the setting is blocked, so if you don't see it, you don't need it.

### If it stops working after a while

Some phone makers aggressively stop background apps, which can disconnect the notification listener. To prevent it:

- Set **Settings > Apps > NotifyControl > Battery** to **Unrestricted** (the wording varies by phone).
- Check your manufacturer's auto-start or "sleeping apps" list and make sure NotifyControl isn't in it.

[dontkillmyapp.com](https://dontkillmyapp.com) lists the specific steps for each brand.

### Updating

Download the new APK and install it over the old one. Your rules are kept, as long as the new version comes from the same developer and has a higher version number.

### Uninstalling

Uninstalling removes all your rules and saved data. Notification access is removed automatically.

### Build from source

If you'd rather build it yourself:

1. Install [Android Studio](https://developer.android.com/studio).
2. Clone this repository and open it in Android Studio.
3. Let Gradle sync, then run the app on a device or emulator. A real phone is recommended, because notification behavior differs from the emulator.
4. Follow steps 4 to 6 from the install instructions above.

## Privacy

- The app reads notifications locally and has no network access.
- Message text is never written to disk. The only place message content is kept is a short-lived, in-memory snapshot used for the silent copy, and it disappears when the service restarts.
- The database stores your rules, plus package names, conversation IDs, group names, and sender names the app has seen, to populate the pickers. Entries not seen for 30 days are deleted.
- The installed-apps list is read locally to fill the app picker, and is not stored or shared.

## Known limitations

These come from testing on real phones with WhatsApp and Google Messages, and some are limits of the Android platform.

- **The original can alert briefly on rare occasions.** The app can only react after a notification is posted, so a notification may buzz for a moment before it is cancelled. This is a little more common when notifications are being spammed rapidly.
- **Chat apps bundle messages.** WhatsApp updates one notification per chat instead of posting a new one per message. Cancelling an update therefore also removes the earlier messages in that bundle, which is why Drop mode shows a copy. The messages are still in the app.
- **Per-sender rules in groups use the newest message.** If the latest message is from a muted person, the whole bundled notification is cancelled.
- **The silent copy is a plain notification.** It opens the chat when tapped, but has no Reply or Mark as read buttons. The header also says "NotifyControl", because Android labels a notification with the app that posted it.
- **A copy can go stale.** If you read the chat while a copy is showing, the copy stays until its interval ends, or until you tap or swipe it, because Android doesn't report the removal of a notification the app already cancelled.
- **Sender detection depends on the app.** It works best for apps that mark their notifications as messages. Some apps use event wording as the title, such as "Mentioned you", so that text appears in the sender list.
- **Throttle state is kept in memory.** If Android restarts the service, the first notification afterward always passes.
- **Only tested with WhatsApp and Google Messages.** Other apps may expose their data differently.



### Run Unit Tests:
./gradlew testDebugUnitTest

## Tech stack

Kotlin, Jetpack Compose (Material 3), Room with KSP, Kotlin coroutines and Flow, and `NotificationListenerService`.

## Roadmap

- A "latest message, silent" overflow mode that keeps the copy up to date without alerting
- App Icons in the App Picker dropdown menu within the Add Rule screen
- QUEUE rule type that sends notifications through, but staggered with an interval
- Support for rules scoped to a notification channel in the UI

## License

This project is licensed under the MIT License. See the [LICENSE](LICENSE) file for details.
