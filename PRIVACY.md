# Privacy policy

Effective 22 December 2026. This policy covers both editions of Super Launcher
(`com.supernova.launcher`) on Google Play, F-Droid and GitHub.

## In short

Super Launcher collects no personal data. It has no analytics, ads, accounts
or tracking. The launcher processes your data on your device.

The offline edition on F-Droid and GitHub has no internet permission.
Starting with v0.3.7, the online edition on Google Play and GitHub includes
Android’s internet permission (`INTERNET`). In v0.3.7, the launcher makes
no network requests of its own. Web searches still open in your browser.

## What Super Launcher reads locally

Each of these is used only on the device, only for the feature named, and
most are off until you turn the feature on.

| Access | Used for | When it is asked for |
| --- | --- | --- |
| Installed apps (`QUERY_ALL_PACKAGES`) | Showing your apps in the drawer, on the home screen and in search, and the Activities picker | Granted at install |
| Contacts (`READ_CONTACTS`) | Contacts in search results and the feed's contacts card | Only when you turn on contact search or that card |
| Calendar (`READ_CALENDAR`) | The feed's upcoming events card | Only when you add that card |
| Notification access | Notification badges, notifications in an app's long-press menu, and the feed's media card | Only when you turn on one of these |
| Accessibility service | Locking the screen, opening Recent apps and opening Quick settings from a gesture. It reads no screen content and nothing you type | Only after you agree in Super Launcher's dialog and switch it on in Android's settings |
| Device admin (force lock only) | Locking the screen from a gesture, as an alternative to the accessibility service. It can't wipe data or change passwords | Only if you choose this lock method |
| Phone (`CALL_PHONE`) | Direct dial shortcuts and the call button on contacts in search results | The first time you use either action. If you decline, the dialer opens with the number filled in. |
| Post notifications | The "Test notification badge" row in Settings | Only when you tap that row |
| Private space apps (`ACCESS_HIDDEN_PROFILES`) | Showing Android 15+ private space apps while Super Launcher is your home app | Granted at install |
| Set wallpaper, close apps, request uninstall | Setting a wallpaper you picked, the optional Close app row, and uninstalling an app you chose | Granted at install; used only when you take that action |

## What Super Launcher stores locally

Your layout, settings, icons, folders, drawer groups, automatic backups and
a crash log are kept in Super Launcher's private app storage on your phone.
Uninstalling Super Launcher, or clearing its storage, deletes them.

## When something leaves your phone

Other apps and Android may send data off your device when you use these features.

- **Web search.** Tapping a web search result opens your browser with your
  query on the search engine you picked. From then on that search engine's
  and that browser's privacy policies apply.
- **Sharing.** Export backup and Share crash log hand a file to the app you
  choose. The crash log holds the error, the app version and the device
  model, and is sent only if you share it.
- **Report an issue** opens a new GitHub issue in your browser with the app
  version, Android version and device model filled in. You can edit or
  remove these before posting.
- **Android backup.** If Android's own backup is on, it may back up your
  Super Launcher layout and settings or copy them to a new phone. Search history,
  app usage, automatic snapshots and crash logs stay in local app storage.

## Children

Super Launcher is not aimed at children and collects no data from anyone.

## Changes

Changes to this policy are published in this file in the source repository,
with a new effective date. Its history is public.

## Contact

Questions: open an issue at https://github.com/tanujnotes/Supernova/issues.
