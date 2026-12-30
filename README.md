<p align="center">
  <strong>English</strong>　·　<a href="https://github.com/Ltfh-Inf/Memeo/blob/main/README_zh_CN.md">简体中文</a>　·　<a href="https://github.com/Ltfh-Inf/Memeo/blob/main/README_zh_TW.md">繁體中文</a>　·　<a href="https://github.com/Ltfh-Inf/Memeo/blob/main/README_ja.md">日本語</a>
</p>

<p align="center">
  <img src="./docs/images/memeo.png" alt="Memeo cat with a magnifying glass" width="76" height="76">
</p>

<h1 align="center">Memeo</h1>

<p align="center">
  <strong>You can picture the perfect meme. But can you find it among the thousands you’ve saved?</strong><br>
  Skip the endless scroll through your gallery. Save your memes in Memeo and <strong>find the one you want in no time!</strong><br>
  You can also save photos, screenshots, wallpapers and other images in Memeo and find them by tag or description.
</p>

<p align="center">
  <a href="https://github.com/Ltfh-Inf/Memeo/releases/latest"><img src="./docs/images/download-en.svg" alt="Download the latest APK" width="274" height="46"></a>
  &nbsp;
  <a href="https://github.com/Ltfh-Inf/Memeo/releases"><img src="./docs/images/release-log-en.svg" alt="Release notes" width="178" height="46"></a>
</p>

<p align="center">
  <sub>Android 8.0+　·　ARM64 / ARM32　·　<a href="#license">MITNC-1.0</a></sub>
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="./docs/images/hero-en-night.png">
    <img src="./docs/images/hero-en-light.png" width="100%" alt="Tag a cat meme and search for “cat melon” from the floating bubble in a chat">
  </picture>
  <br><sub>Save it as “A black cat eating watermelon”. Next time, even “melon” will find it.</sub>
</p>

<p align="center">
  <a href="#features">Features</a> · <a href="#quick-start">Quick start</a> · <a href="#batch-editing">Batch editing</a> · <a href="#compatibility">Compatibility</a> · <a href="#installation-and-updates">Installation and updates</a> · <a href="#build-from-source">Build from source</a> · <a href="#support">Support Memeo</a>
</p>

## Features

- **Search with what you remember.** Use spaces between keywords to search tags and descriptions together. In `cat melon`, “cat” can match a tag and “melon” can match the description.
- **Stay in the conversation.** Tap the floating bubble to see your frequent tags and nine most used memes. Drag a meme straight into the chat.
- **Organize several memes at once.** Tag all new images or select a group, then review the descriptions individually. When you edit a batch, review only the images that will change.
- **Use Memeo offline.** Organize, search and drag images on your device. Memeo never reads your chats or requires an accessibility service.

## Quick start

1. **Save.** Tap **+** at the bottom of the home screen to choose images from your gallery, or choose **Save to Memeo** from another app’s share menu. Enter a tag or a description and tap **Save**.
2. **Find.** Tap **Enable** on the home screen and allow Memeo to display over other apps. Back in your chat, tap the bubble and enter a keyword.
3. **Send.** Touch a meme and drag right away. Once the panel moves aside, release over the chat history. To cancel, drag to the bottom of the screen and release when the bar turns red.

**Want a closer look?** Press and hold a meme in the floating panel. Slide to another meme to preview it, then lift your finger to close the preview. Leave the search field empty to browse your entire library page by page.

## Batch editing

Press and hold a meme on the home screen to start selecting images. Tap **Edit tags** or **Edit descriptions** at the bottom. Your selection carries over between searches. **Select all** applies to the current results only.

<p align="center">
  <a href="./docs/images/batch-en.svg"><img src="./docs/images/batch-en.svg" width="100%" alt="Select four memes, add a tag to two of them or append a description to all four"></a>
  <br><sub>Two of the four memes already have the “fave” tag. When you add it, only the other two appear in the preview and get updated.</sub>
</p>

- **Edit tags.** Add or remove tags, replace a specific tag, or overwrite all tags. Adding a tag twice won’t create a duplicate.
- **Edit descriptions.** Append text on a new line, overwrite descriptions or clear them. Memeo skips images that would have neither tags nor a description.
- **Made a mistake?** Tap **Undo** after saving to reverse the last batch edit. Undo is available until you leave selection mode.

<details>
<summary>What happens to originals and previously saved files during a batch import?</summary>

New images share the same tags and description. For eligible photos, **Copy** leaves the original in place and **Move** transfers it to the Memeo album. Change the default in **Settings → Gallery imports**.

Selecting a single file already in Memeo opens its editor. Batch imports skip saved files and keep their existing tags and descriptions. Separate files can be saved individually even if their contents match.

</details>

## Compatibility

### Operating systems

| Platform | Availability |
| --- | :---: |
| Android | ✅ Android 8.0 or later |
| iOS | No native app |
| macOS | No native app |
| Windows | No native app |

### Interface languages

Memeo follows your system language by default. If none of your preferred languages are supported, it uses English. You can switch languages in the app.

| Language | Language menu |
| --- | :---: |
| ✅ 简体中文 | 设置 → 语言 |
| ✅ 繁體中文 | 設定 → 語言 |
| ✅ English | Settings → Language |
| ✅ 日本語 | 設定 → 言語 |

### Chat apps

These results cover dragging images from Memeo’s floating panel into a chat on Android. Behavior may vary by system and app version.

| App | Still images | Animated GIFs |
| --- | :---: | :---: |
| QQ | ✅ Can send | ✅ Plays in chat |
| WeChat | ✅ Can send | ⚠️ May appear as a still image or fail to send |
| X (formerly Twitter) | ✅ Can send | ✅ Plays in chat |
| Telegram | Untested | Untested |
| Facebook | Untested | Untested |
| WhatsApp | Untested | Untested |
| Discord | Untested | Untested |

**Sending GIFs in WeChat**　To keep the animation, tap **+ → Album** in your chat and select the original GIF from the `memeo` album.

## Installation and updates

Download the APK from the [latest release](https://github.com/Ltfh-Inf/Memeo/releases/latest). You only need the APK. Memeo handles `version.json` automatically.

Already using Memeo? Go to **Settings → About → Check for updates**. Choose **Open GitHub** to see the release or **Update now** to download and verify the APK in the app. Android will ask you to confirm installation. If an older version can’t check for updates, install the latest APK over your current version.

See the [user guide in Simplified Chinese](https://github.com/Ltfh-Inf/Memeo/blob/main/使用说明.md) for first-time setup, overlay permissions and gallery import options.

## Build from source

Install JDK 17 and Android SDK 35, then run this command from the repository root.

```sh
./gradlew :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. For tests and signing, see the [developer notes in Simplified Chinese](https://github.com/Ltfh-Inf/Memeo/blob/main/docs/development.md).

<a name="support"></a>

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

## Use and sharing

Memeo does not supply memes. You decide which images to import and whom to share them with. You are responsible for how you use them. Respect copyright, privacy, image rights and the rules of the receiving platform.

Text recognition runs offline by default. To use a vision model compatible with OpenAI Chat Completions, select **Settings → Image text recognition → Online**, then open **AI service**. Online recognition sends new images to your provider and may incur fees. Memeo asks before sending a batch by default. You can restore the prompt in AI service settings.

See **Settings → Disclaimer** for the full notice. Starting with 0.2.49, Memeo checks GitHub for updates when you open the home screen, at most once a day. You can turn this off in Settings. Downloads start only when you request them. The illustrations use sample memes and a fictional group chat.

## License

This project uses the [MIT + NO CLAUDE License (MITNC-1.0)](https://github.com/Ltfh-Inf/Memeo/blob/main/LICENSE).
