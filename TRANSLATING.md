# Translating Super Launcher

Thank you for helping! Every language is one file:

| | English | Your language, e.g. German |
|---|---|---|
| App | `app/src/main/res/values/strings.xml` | `app/src/main/res/values-de/strings.xml` |
| Store listing | `fastlane/metadata/android/en-US/` | `fastlane/metadata/android/de-DE/` |

Text that isn't translated yet shows in English, so a part of a language is welcome too. A new language ships once about 90% of it is translated and someone fluent has read it through. Right-to-left languages need work on the layouts first: please open an issue before starting one.

## How to send a translation

Send one language at a time, based on the **`dev` branch**. To start a new language, copy the English file into a new `values-xx` folder (`values-it`, or `values-pt-rBR` with a region) and translate it. The app offers the language by itself.

Then open an issue and attach the file (zip it or rename it to `.txt` if GitHub won't take `.xml`), or link to the commit in your fork. Say which language it is and whether it's new or a fix. If you can open a pull request to `dev`, that works too.

## Rules

* **Keep placeholders**: `%1$s`, `%2$d`, `%s`, `%d` and `%%` all stay. You may move them around; the number says which one is which.
* **Leave out** lines marked `translatable="false"`, and keep the name Super Launcher as it is.
* **Escape** apostrophes and straight quotes: `\'` and `\"`. Keep `\n` (a new line) and tags such as `<u>`.
* **Plurals** need the forms your language has, which may not be the ones English has. Czech, Polish and Russian have `one`, `few`, `many` and `other`; French, Italian, Spanish and Portuguese have `one`, `many` and `other`; Greek and Turkish use `one` and `other`. Chinese and Japanese use only `other`. Keep the number in every form.
* **Keep it short.** Most texts are buttons, menu rows or settings. If a translation is much longer than the English, look for a shorter one.
* **Use Android's own words** for things Android has: recent apps, quick settings, notification access, private space, work profile.
* **Use one word for one thing**, as below. A text that names a setting or a page uses that setting's own translation.
* **Read the comments** above the English texts. They say where short ones are shown ("Clear" is a kind of glass in one place and a button in another).

## Words

| English | German | Spanish | French | Polish | Portuguese (Brazil) | Russian | Italian | Chinese (Simplified) | Greek | Turkish | Japanese | Chinese (Traditional) | Czech | Dutch |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Home screen | Startbildschirm | pantalla de inicio | écran d’accueil | ekran główny | tela inicial | главный экран | schermata Home | 主屏幕 | Αρχική οθόνη | Ana ekran | ホーム画面 | 主畫面 | plocha | startscherm |
| Home page (the main one) | Startseite | página principal | page d’accueil | strona główna | página principal | главная страница | pagina principale | 主页 | Αρχική σελίδα | Ana sayfa | メインページ | 首頁 | domovská stránka | startpagina |
| Dock | Dock | dock | dock | dock | dock | док-панель | dock | Dock 栏 | Dock | Dock | ドック | Dock | dok | dock |
| App drawer | App-Drawer | cajón de aplicaciones | tiroir d’applications | menu aplikacji | gaveta de apps | меню приложений | cassetto delle app | 应用抽屉 | συρτάρι εφαρμογών | uygulama çekmecesi | アプリドロワー | 應用程式抽屜 | nabídka aplikací | app-lade |
| Feed | Feed | feed | flux | kanał informacji | feed | лента | feed | 信息流 | Ροή | Akış | フィード | 資訊頁 | informační stránka | feed |
| Card (in the feed) | Karte | tarjeta | carte | karta | cartão | карточка | card | 卡片 | κάρτα | kart | カード | 卡片 | karta | kaart |
| Tab | Tab | pestaña | onglet | zakładka | aba | вкладка | scheda | 标签页 | καρτέλα | sekme | タブ | 分頁 | karta | tabblad |
| Folder | Ordner | carpeta | dossier | folder | pasta | папка | cartella | 文件夹 | φάκελος | klasör | フォルダ | 資料夾 | složka | map |
| Notification badge | Benachrichtigungs-Badge, Badge | insignia de notificación | pastille de notification | plakietka powiadomienia | emblema de notificação | бейдж уведомлений, бейдж | badge di notifica, badge | 通知角标、角标 | ένδειξη | bildirim rozeti, rozet | 通知バッジ、バッジ | 通知標記、標記 | odznak oznámení | meldingsbadge, badge |
| Label (under an icon) | Beschriftung | etiqueta | libellé | etykieta | rótulo | подпись | etichetta | 名称 | ετικέτα | etiket | ラベル | 名稱 | popisek | label |
| Icon pack | Icon-Paket | paquete de iconos | pack d’icônes | paczka ikon | pacote de ícones | набор иконок | pacchetto di icone | 图标包 | πακέτο εικονιδίων | simge paketi | アイコンパック | 圖示包 | balíček ikon | icoonpakket |
| Themed icons | Themen-Icons | iconos temáticos | icônes thématiques | ikony tematyczne | ícones temáticos | тематические иконки | icone a tema | 主题图标 | θεματικά εικονίδια | temalı simgeler | テーマ別アイコン | 主題圖示 | tematické ikony | iconen met thema |
| Gesture | Geste | gesto | geste | gest | gesto | жест | gesto | 手势 | χειρονομία | hareket | ジェスチャー | 手勢 | gesto | gebaar |
| Swipe up | Nach oben wischen | deslizar hacia arriba | balayage vers le haut | przesunięcie w górę | deslizar para cima | свайп вверх | scorri verso l’alto | 上滑 | σύρση προς τα πάνω | yukarı kaydırma | 上にスワイプ | 向上滑動 | přejetí nahoru | omhoog vegen |
| Long-press menu, popup menu | Kontextmenü | menú contextual | menu contextuel | menu podręczne | menu de contexto | контекстное меню | menu contestuale | 长按菜单 | μενού παρατεταμένου πατήματος | uzun basma menüsü | 長押しメニュー | 長按選單 | vyskakovací nabídka | contextmenu |
| Backup | Sicherung | copia de seguridad | sauvegarde | kopia zapasowa | backup | резервная копия | backup | 备份 | αντίγραφο ασφαλείας | yedek | バックアップ | 備份 | záloha | back-up |
| Speaks to the user as | du | tú | vous | ty | você | вы | tu | 你 | εσείς | siz | です・ます | 你 | vy | je |

## For maintainers

**Changing English text**

* *New text*: add it in English only, with a comment if its meaning isn't plain.
* *Text removed*: delete it from every `values-xx` file in the same commit. Lint fails on one left behind.
* *Its meaning changed*: give it a new name and remove the old one, so no language keeps saying the old thing. A spelling fix can keep the name.
* Never build a sentence out of pieces, and never store or compare translated text: it changes with the language. Store an id instead (see `SmartCategory.key`).

**Before a release**: stop changing text two or three days ahead, merge the open translations, and look through each language that changed on a phone. A missing translation doesn't hold a release up.

**Checking**: `./gradlew :app:lintDebug` checks the placeholders, plurals and left-over texts. Debug builds also have two made-up languages: English (XA) makes text longer and adds accents, so text that is cut off or was never put in `strings.xml` stands out; Arabic (XB) mirrors the layout.

Pick the language in Android's settings, under Super Launcher's app info (Android 13 and later; before that Super Launcher follows the phone). Close Super Launcher's own settings first: on Android 13, seen on a Samsung, the system refuses the change ("Can't change activity type once set") while they are open, even in the background.

**Weblate**: translations can also be made in the browser with [Weblate](https://weblate.org), which sends them as pull requests. Point it at the `dev` branch, with pull requests as the way to send changes (never pushes to a branch), and set up two components:

| | App | Store listing |
|---|---|---|
| File format | Android String Resource | App store metadata files |
| File mask | `app/src/main/res/values-*/strings.xml` | `fastlane/metadata/android/*` |
| Monolingual base language file | `app/src/main/res/values/strings.xml` | `fastlane/metadata/android/en-US` |
| Source language | English (United States) | English (United States) |
| Translation license | AGPL-3.0 | AGPL-3.0 |

Turn on the *Cleanup translation files* add-on for the App component, and leave `changelogs/` out of the store listing: release notes are in English only.

## Thanks

* Czech: [@I3elphegor](https://github.com/I3elphegor)
* Dutch: [@Sthroos](https://github.com/Sthroos)
* French: [@madvik](https://github.com/madvik)
* German: [@R7010A](https://github.com/R7010A)
* Japanese: [@Banana-Niku87729](https://github.com/Banana-Niku87729)
* Polish: [@tmpjx555](https://github.com/tmpjx555)
* Traditional Chinese: [@ShiroMiruku](https://github.com/ShiroMiruku)
