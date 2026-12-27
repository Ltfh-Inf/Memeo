<p align="center"><img src="docs/images/memeo.png" alt="Memeo" width="88" height="88"></p>

<h1 align="center">Memeo</h1>

<p align="center">Find your meme in no time.</p>

<p align="center"><strong>English</strong>　·　<a href="./README_zh_CN.md">简体中文</a>　·　<a href="./README_zh_TW.md">繁體中文</a>　·　<a href="./README_ja.md">日本語</a></p>

<p align="center">
  <img src="docs/images/version.svg" alt="v0.2.45">
  <img src="docs/images/android.svg" alt="Android 8.0+">
  <a href="./LICENSE"><img src="docs/images/license.svg" alt="MITNC-1.0"></a>
</p>

<p align="center"><a href="#features">Features</a> · <a href="#quick-start">Quick start</a> · <a href="#compatibility">Compatibility</a> · <a href="#build-from-source">Build from source</a></p>

<p align="center">
  <strong>You can picture the perfect meme. But can you find it among the thousands you’ve saved?</strong><br>
  Skip the endless scroll through your gallery. Save your memes in Memeo and <strong>find the one you want in an instant!</strong>
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/hero-en-night.png">
    <img src="docs/images/hero-en-light.png" width="96%" alt="Tag a cat meme, open the floating search bubble in a sample chat and search for “cat melon”">
  </picture>
  <br><sub>The preview uses a fictional group chat and sample memes.</sub>
</p>

## Features

- **Search with what you remember.** Tag an image `cat` or add a description like “A black cat eating watermelon”. Search by keyword to find the meme.
- **Stay in the conversation.** Open the floating bubble to see your nine most used memes and frequently used tags. Leave the search field blank to page through your library.
- **Keep your library local.** Organizing, searching and dragging memes works offline. Memeo never reads your chats or requires an accessibility service. It contacts GitHub only when you check for or download an update.

## Quick start

### ① Save a meme

Tap **+** at the bottom of Memeo’s home screen to pick an image from your gallery, or choose **Save to Memeo** from another app’s share menu. Add a tag or a description and tap **Save**.

Select multiple images to give them the same tags and description. A batch skips files already in Memeo. Selecting one saved file opens its editor. Separate files stay separate even when their contents match.

### ② Find a meme

Tap **Enable** on Memeo’s home screen to turn on the floating bubble. Back in your chat, tap the bubble and type a keyword you remember.

### ③ Send a meme

Touch the meme and start dragging right away. Once the panel moves aside, release over the message history to send it without leaving the conversation.

**Tips**

- **Batch edit** — Hold a meme on the home screen to select several. Edit tags or descriptions, preview the changes on each image and undo the last edit.
- **Preview** — Press and hold to enlarge a meme. Slide to another meme to preview it, then lift your finger to close the preview.
- **Cancel** — Drag to the bottom of the screen and release when the cancel bar turns red.
- **Frequently used memes** — Open the bubble with the search field empty to see your nine most used memes.

For first-time setup, overlay permissions and gallery import options, see the [user guide in Simplified Chinese](./使用说明.md).

## Compatibility

### Operating systems

| Platform | Availability |
| --- | :---: |
| Android | ✅ Android 8.0 or later |
| iOS | No native app |
| macOS | No native app |
| Windows | No native app |
| Linux | No native app |
| HarmonyOS NEXT | No native app |

### Interface languages

Memeo follows your system preferences and falls back to English if none of your preferred languages are supported. To switch manually, open **Settings → Language**.

| Language | Language menu |
| --- | :---: |
| ✅ 简体中文 | 设置 → 语言 |
| ✅ 繁體中文 | 設定 → 語言 |
| ✅ English | Settings → Language |
| ✅ 日本語 | 設定 → 言語 |

### Chat apps

These results cover dragging images from Memeo’s floating bubble into a chat on Android. Behavior may vary by OS and app version.

| App | Still images | Animated GIFs |
| --- | :---: | :---: |
| QQ | ✅ Sent | ✅ Plays in chat |
| WeChat | ✅ Sent | ⚠️ May appear as a still image or fail to send |
| Telegram | Untested | Untested |
| Facebook | Untested | Untested |
| Messenger | Untested | Untested |
| WhatsApp | Untested | Untested |
| Discord | Untested | Untested |
| LINE | Untested | Untested |
| Instagram | Untested | Untested |
| Signal | Untested | Untested |

Untested apps may work if they accept images dragged from other Android apps. Check the conversation before retrying to avoid sending a duplicate.

## Use and sharing

You choose which images to add and who receives them. Memeo does not supply memes. Respect copyright, privacy and the rules of the app you share to. You are responsible for your actions under applicable law.

Open **Settings → Disclaimer** to review the full notice at any time. **Settings → About** includes help, version details, the project license and third-party notices. Both pages work offline.

**Check for updates** in **Settings → About**. When a newer version is available, choose **Open GitHub** to view its [release page](https://github.com/Ltfh-Inf/Memeo/releases/latest) or **Update now** to download and verify the APK in Memeo. Android asks you to confirm installation. If you use 0.2.39 or earlier, install the first upgrade manually.

## Build from source

With JDK 17 and Android SDK 35 installed, run `./gradlew :app:assembleDebug` from the repository root. The debug APK appears in `app/build/outputs/apk/debug/`. See the [developer notes in Simplified Chinese](./docs/development.md) for tests and signing.

## ❤️ Support Memeo

If Memeo has helped you spend less time scrolling through your gallery and get a few more jokes in before the moment passes, give the project a star ⭐!

You can also buy me a coffee ☕ to support ongoing development.

Found a bug or have an idea for a new feature? Let me know in [Issues](https://github.com/Ltfh-Inf/Memeo/issues).

**Every contribution helps Memeo grow.** Here’s what your support can help me do.

- 🏪 Cover Google Play and Apple developer account fees and work toward publishing Memeo in both stores.
- 💻 Bring Memeo to iOS, macOS and Windows.
- 🛠️ Build new features, fix bugs and make Memeo easier to use.
- 🌍 Add more languages and improve translations for users around the world.

| WeChat Pay | Alipay |
| :---: | :---: |
| <img src="docs/images/memeo.png" alt="" width="108"><br>QR code pending | <img src="docs/images/memeo.png" alt="" width="108"><br>QR code pending |

Thank you for every star ⭐, every suggestion and every cup of coffee ☕.

*Donations are entirely optional and have no effect on how you use Memeo.*

## License

This project is licensed under the [MIT + NO CLAUDE License (MITNC-1.0)](./LICENSE).
