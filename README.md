<p align="center"><img src="docs/images/memeo.png" alt="Memeo" width="88" height="88"></p>

<h1 align="center">Memeo</h1>

<p align="center">Find a meme and drag it into the chat you’re already in.</p>

<p align="center"><strong>English</strong>　·　<a href="./README_zh_CN.md">简体中文</a>　·　<a href="./README_zh_TW.md">繁體中文</a>　·　<a href="./README_ja.md">日本語</a></p>

<p align="center">
  <img src="docs/images/version.svg" alt="v0.2.39">
  <img src="docs/images/android.svg" alt="Android 8.0+">
  <a href="./LICENSE"><img src="docs/images/license.svg" alt="MITNC-1.0"></a>
</p>

<p align="center"><a href="#features">Features</a> · <a href="#quick-start">Quick start</a> · <a href="#phone-compatibility">Phones</a> · <a href="#chat-compatibility">Chat compatibility</a> · <a href="#build-from-source">Build from source</a></p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/hero-en-night.png">
    <img src="docs/images/hero-en-light.png" width="96%" alt="Tag a cat meme, open the floating search bubble in a sample chat and search for “cat melon”">
  </picture>
  <br><sub>The preview uses a fictional group chat and sample memes.</sub>
</p>

## Features

- **Search with what you remember.** Tag an image `cat` and describe it as “A black cat eating watermelon”. Search for `cat melon`. One word can match a tag and another can match the description.
- **Stay in the conversation.** Open the floating bubble to see your nine most used memes and frequently used tags. Leave the search field blank to page through your library.
- **Keep your library local.** Memeo requests no internet permission, reads no chat messages and needs no accessibility service. Tags, descriptions and usage history stay on your device.

## Quick start

On first launch or your first import from another app, tap **Agree** to continue. **Exit** leaves the image untouched. The floating bubble stays off until you agree.

1. **Add a meme.** Tap + on the home screen or choose “Save to Memeo” from another app’s share menu. Add at least one tag or a description.
2. **Find it in a chat.** Allow Memeo to display over other apps, then tap the floating bubble in your chat. Press and hold to preview, slide to another image to compare, and release to close the preview.
3. **Send it.** Start dragging immediately. When the panel moves aside, release over the message history. Tapping alone won’t send anything. To cancel, drag to the bottom and release when the bar turns red.

When a local gallery image can be moved, Memeo asks each time and preselects Copy. **Move puts the original in `Pictures/memeo/`. Deleting that meme later also deletes the original.** Change the import default or the app language in Settings.

## Phone compatibility

Memeo runs on **Android 8.0 and later**. There is no native app for iOS or HarmonyOS NEXT. You can organize and search your library without overlay permission. To use the bubble in another app, allow Memeo to display over other apps.

| Android version | What changes |
| --- | --- |
| 8.0–9 | Gallery imports use Copy only. Saving images requires storage permission. |
| 10 and later | Choose Copy or Move for eligible local gallery originals. Images shared from QQ and WeChat are still copied. |
| 13 and later | Set Memeo’s [app language](https://developer.android.com/guide/topics/resources/app-languages) in Android Settings. Turning on the bubble manually may prompt you to allow notifications. |
| 14 and later | If Android asks for photo access, you can [allow selected photos only](https://developer.android.com/about/versions/14/changes/partial-photo-video-access). Include the original you’re importing. |

We verified **installation over the previous version, launch and the first-use disclaimer** for Memeo 0.2.39 on a Samsung Galaxy S24 Ultra (One UI 9.0, Android 17). We have no separate test results for Xiaomi HyperOS, ColorOS, OriginOS or MagicOS yet.

**Bubble missing after a restart?** Unlock your phone and open Memeo once. If the bubble returns, check whether your phone limits automatic startup or background activity for Memeo.

## Chat compatibility

These results come from Android phone tests. Behavior can vary by OS and chat app version. The receiving app may ask for confirmation.

| App | Still images | Animated GIFs |
| --- | --- | --- |
| QQ | Sent, sometimes as stickers | Sent and played in the conversation |
| WeChat | Sent | **May arrive as a still image or fail to send** |

- **QQ** — Drop in the message history between the contact header and the input field. Dropping elsewhere may just open a full-size preview.
- **WeChat** — To keep the animation, open **+ → Album** in the current chat and choose the original GIF from `memeo`.

Other chat apps must support Android’s cross-app image drag and drop. Check the conversation before retrying to avoid sending a duplicate.

## Use and sharing

You choose which images to add and who receives them. Memeo does not supply memes. Respect copyright, privacy and the rules of the app you share to. You are responsible for your actions under applicable law.

Open **Settings → Disclaimer** to review the full notice at any time. **Settings → About** includes help, version details, the project license and third-party notices. Both pages work offline.

## Build from source

With JDK 17 and Android SDK 35 installed, run `./gradlew :app:assembleDebug` from the repository root. The debug APK appears in `app/build/outputs/apk/debug/`. See the [developer notes in Simplified Chinese](./docs/development.md) for tests and signing.

## License

Memeo’s original code and assets use the [MIT + NO CLAUDE 1.0](./LICENSE) source-available license. It excludes Anthropic and other parties defined in the license. Third-party components retain their own licenses.
