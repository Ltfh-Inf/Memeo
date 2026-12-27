<p align="center"><img src="docs/images/memeo.png" alt="Memeo" width="88" height="88"></p>

<h1 align="center">Memeo</h1>

<p align="center">Find a meme and drag it into the chat you’re already in.</p>

<p align="center"><strong>English</strong>　·　<a href="./README_zh_CN.md">简体中文</a>　·　<a href="./README_zh_TW.md">繁體中文</a>　·　<a href="./README_ja.md">日本語</a></p>

<p align="center">
  <img src="docs/images/version.svg" alt="v0.2.39">
  <img src="docs/images/android.svg" alt="Android 8.0+">
  <a href="./LICENSE"><img src="docs/images/license.svg" alt="MITNC-1.0"></a>
</p>

<p align="center"><a href="#features">Features</a> · <a href="#quick-start">Quick start</a> · <a href="#chat-compatibility">Chat compatibility</a> · <a href="#build-from-source">Build from source</a></p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/hero-en-night.png">
    <img src="docs/images/hero-en-light.png" width="96%" alt="Tag a cat meme, open the floating search bubble in a sample chat and search for “cat melon”">
  </picture>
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

For local gallery imports, Memeo asks each time and preselects Copy. **Move puts the original in `Pictures/memeo/`. Deleting that meme later also deletes the original.** Change the import default or the app language in Settings.

## Chat compatibility

| App | What to expect |
| --- | --- |
| QQ | Drop between the contact header and the message box. QQ may send the image as a sticker. |
| WeChat | Still images work. **GIFs may appear as still images or fail to send.** To keep the animation, open + → Album in the current chat and select the original from `memeo`. |

The receiving app decides whether to accept the drop or ask for confirmation. The preview uses a fictional group chat and sample memes.

## Use and sharing

You choose which images to add and who receives them. Memeo does not supply memes. Respect copyright, privacy and the rules of the app you share to. You are responsible for your actions under applicable law.

Open **Settings → Disclaimer** to review the full notice at any time. **Settings → About** includes help, version details, the project license and third-party notices. Both pages work offline.

## Build from source

With JDK 17 and Android SDK 35 installed, run `./gradlew :app:assembleDebug` from the repository root. The debug APK appears in `app/build/outputs/apk/debug/`. See the [developer notes in Simplified Chinese](./docs/development.md) for tests and signing.

## License

Memeo’s original code and assets use the [MIT + NO CLAUDE 1.0](./LICENSE) source-available license. It excludes Anthropic and other parties defined in the license. Third-party components retain their own licenses.
