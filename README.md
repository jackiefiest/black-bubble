# Black Bubble

Black Bubble reads replies aloud in the ChatGPT conversation you already use. You can speak your next question when the bubble says **Listening**. It works in an open browser tab, and there is a version for Samsung phones further down this page. You use your usual ChatGPT account and choose the voice that reads the answer.

Black Bubble is an independent project. It isn’t made, approved or supported by OpenAI, ElevenLabs or Fish Audio.

## What happens when you press Talk

1. Open your chat and keep the tab in the foreground. Choose a reply voice using the waveform button. Press **Talk hands-free** and allow the microphone and speech recognition if your browser asks.
2. When you see **Listening**, speak. When you have been quiet for about two and a half seconds, Black Bubble puts the words in the message box and presses ChatGPT’s Send button for you. There is no separate send confirmation. If a call stops in the middle of your turn, the words it heard are left in the message box, unsent.
3. It watches for the completed reply to that question. With **ChatGPT’s own voice**, it uses the page’s **Read aloud** control. What you hear depends on the voice ChatGPT makes available. With **Device voice**, an installed voice reads the reply. There are also two paid options, described below.
4. After playback, the microphone opens for your next question. Press the square stop button to end the call. If it pauses, the words under **Paused** tell you why.

## Chrome 0.3.17

This desktop browser extension has been used in signed-in ChatGPT conversations in Chrome on one Windows computer, with a real microphone and speakers: long back-and-forth conversations on build 0.3.16, and one spoken turn of about 400 words on the build before that. ChatGPT’s own voice, a device voice and ElevenLabs have each been heard working on 0.3.16. Fish Audio has not been tested by us yet. Nothing has been tried on other computers or other Chrome-family browsers yet.

Build 0.3.17 fixes four things found when the code was reviewed on the day 0.3.16 came out. A cough or a knock before your first word no longer ends the call. A tap on Black Bubble’s own call screen during playback no longer pauses the call when the reply ends. On a brand-new chat, the dictate button now tells you to use Talk hands-free. Choosing **Device default** in Voice settings now stays chosen. These four changes were checked by reading the code and by a short spoken test in Chrome on the same Windows computer: a normal turn, a cough before the first word, and a tap on the call screen during playback. They have not had a long conversation yet.

One thing from that review is not fixed yet. In a small call, pressing ChatGPT’s own stop button while a reply is being read can make the reading start again. Use Black Bubble’s square stop button to end the reading.

To install, click the green **Code** button on this page and choose **Download ZIP**. Unzip it and keep the `chrome` folder somewhere permanent. Type `chrome://extensions` into Chrome’s address bar and press Enter. Turn on **Developer mode** at the top right and leave it on. Click **Load unpacked** and choose the `chrome` folder, the one containing `manifest.json`. Refresh the ChatGPT tab. If you reload the extension later, refresh the tab again. If you turn Developer mode off, Chrome may switch the extension off.

If the bubble says **Paused** before you have spoken, look in the message box at the bottom of the chat. Send or clear any draft or attachment, then start again.

## Android Reader 0.3.36 (Samsung Galaxy)

The phone version is a small Android app called **Black Bubble Reader**. It works with the official ChatGPT app. You talk, it puts your words in the empty message box and presses Send, and when the reply is finished it presses ChatGPT's own **Read aloud** button. It uses Android's accessibility access to do that, so please read **Access and privacy** in [android/README.md](android/README.md) before you install it.

**What it needs.** Android 13 or newer. On Android 12 or older the phone refuses the file with “There was a problem parsing the package.” That message means the phone is too old for this build. It does not mean your download is damaged. We are looking at whether an Android 12 build is possible.

**New in 0.3.36.** The app used to blame the microphone for every speech failure. It now says what went wrong. Every call still starts with private, on-device speech. If your phone cannot do that for its language, the app stops and asks whether to use the phone's own speech service for that one call, and tells you that service may send your voice over the internet. It asks on every call and remembers nothing. If you say no, the call ends and nothing leaves the phone. If you already have 0.3.35, tap the new file and choose **Update**.

**If it says private speech is unavailable for your language.** Check your phone's language and region together. One tester's phone was set to English with the region set to Finland, and private speech had nothing for that pair; changing the region fixed it. You may also be able to download your language in the phone's speech settings.

**What has been tried.** One phone: a Samsung Galaxy S26 Ultra on One UI 9, in English. Build 0.3.35 was installed on that phone from nothing and held calls of up to about ten turns. On the day 0.3.36 was released it was installed over 0.3.35 on that same phone and made one call, which worked as it did before. The new question did not appear there. **The new question has only been run on an emulator. No phone that needs it has shown it yet.** If you see it, please write to hello@sinandsarah.com and tell us what happened. Nothing has been tried by us on other phones, other makers' versions of Android, or other languages.

**Getting it.** Download `Black-Bubble-Reader-0.3.36.apk` from the [Releases page](https://github.com/sinxsarah/black-bubble/releases) on your phone. The source is in the [`android`](android) folder, and `android/README.md` explains how to rebuild the same file yourself.

| | SHA-256 |
| --- | --- |
| `Black-Bubble-Reader-0.3.36.apk` | `11925a7f50d9de5491a1988fff329ebf95069a1e612d9be9be5e0ce0c4037aa1` |
| Signing certificate | `99abdbd457102a52764224086c3fa569673bc5c89e6e0e93ecc4904844278c18` |

### Installing on a Samsung

These are the screens our own phone showed, in order. Another phone may word them differently.

1. Open **My Files**, then **Downloads**, and tap `Black-Bubble-Reader-0.3.36.apk`. Tap **Install**. If the phone says My Files or your browser is not allowed to install apps, allow it.
2. Google Play Protect may say **App scan recommended**, because it has never seen this app. You can tap **Scan app**. On our phone we tapped **More details**, then **Install without scanning**, and confirmed with the phone's PIN.
3. Tap **Open**. Read the note called **Before your first call**, then tap **I understand**.
4. Open **Settings**, then **Accessibility**, then **Installed apps** at the bottom of that page. Black Bubble Reader is there, greyed out. Tap it anyway. The phone says **App was denied access**. Tap **Close**. Samsung does this to any app that did not come from a store.
5. Open **Settings**, then **Apps**, then **Black Bubble Reader**. Tap the three dots at the top right and choose **Allow restricted settings**. Confirm with your PIN or fingerprint. The phone says **Restricted settings allowed**.
6. Go back to **Settings**, **Accessibility**, **Installed apps**, **Black Bubble Reader**. It is no longer grey. Turn on the switch (on our phone it is labelled **Black Bubble Reader shortcut**) and tap **Allow**. A small purple button appears at the edge of the screen. That is Android's own shortcut button for the Reader, and you can leave it alone.
7. Open **Black Bubble Reader** and tap **start a call**. Allow the microphone (**While using the app**). Then open the ChatGPT app, in any conversation, with the message box empty. Wait for the short tone and talk.

It sends when you have been quiet for two seconds, and it reads the answer out loud. Tap **end call** to finish. Touching the dark call screen anywhere else also ends the call. Open Black Bubble Reader afterwards to see why a call stopped.

### Known rough edges in 0.3.36

- The app has no icon yet. It appears as **Black Bubble Reader** with a blank or default icon.
- If you tap **I understand** before turning the accessibility switch on, the front page does not remind you that it is still off. Follow the order above.
- It recognises ChatGPT's English button names only.
- The question about the phone's speech service is written in English and Filipino. A phone set to any other language shows both.
- If you installed an earlier test build called plain **Black Bubble**, that is a different, older app. Uninstall it.

To remove the Reader, turn its switch off in Accessibility and uninstall it like any other app.

OpenAI did not approve this app and has granted us no exception. Their terms have a line about automated tools, quoted in `android/README.md`. Whether you use it with your account is your decision.

The iPhone version is not released.

## Chrome: permissions and where your words go

| Permission or destination | What it does |
| --- | --- |
| Access to `https://chatgpt.com/*` | Chrome needs access to your chat page to see the message box, match your question to the new reply, and use Send and Read aloud. ChatGPT handles the question and any page audio through your existing session. Black Bubble never asks for your ChatGPT password, session token or OpenAI API key. |
| Microphone and speech recognition | The browser turns speech into text. The browser maker controls where dictation is processed and which service it contacts. Black Bubble cannot promise that your voice stays on the device. In Chrome, dictation can mean your voice is sent to Google’s speech service. |
| Local storage | Chrome’s `storage` permission keeps your chosen voice and any provider credentials in this browser profile. The page also remembers preferences such as call size. |
| `https://api.elevenlabs.io/*` | If you choose ElevenLabs, the extension sends the reply text to `https://api.elevenlabs.io/v1/text-to-speech/{voice-id}?output_format=mp3_44100_128` using your ElevenLabs key. The service returns audio and uses your account credits. |
| `https://api.fish.audio/*` | If you choose Fish Audio, the extension sends the reply text and your chosen voice ID to `https://api.fish.audio/v1/tts` using your Fish Audio key. The service returns audio and uses your account credits. We have not tested Fish Audio ourselves yet. |
| Terms link | Opening the terms link takes you to `https://openai.com/policies/terms-of-use/`. It opens only when you choose the link. |

Chrome requests both provider site permissions at installation. Only the provider you choose receives the reply being read and its own key. The settings page reads the voice ID from a pasted share link locally. **Forget key** removes a saved key from this profile. The device voice needs no provider.

Black Bubble has no server, telemetry or voice-cloning feature. It does not save recordings or a separate copy of your conversations. Your dictated messages still become part of your ChatGPT chat. The fonts are bundled and load from the installed files.

## OpenAI’s terms

OpenAI’s terms prohibit “Automatically or programmatically extract data or Output (defined below).” This reader automatically finds the newest completed reply and reads it aloud for accessibility. OpenAI has not approved it. You decide whether to use it with your account. If OpenAI asks us to take it down, we will do so that day. [OpenAI Terms of Use, read November 25, 2026](https://openai.com/policies/terms-of-use/)

## Read the code or report a problem

- For Chrome, start with the [permissions](chrome/manifest.json), the [code that reads and sends on the page](chrome/bubble.js), and the [two provider requests](chrome/background.js).
- For the Android Reader, start with the [permissions](android/AndroidManifest.xml), the [list of what it may press](android/src/app/blackbubble/reader/Target.java), and the [code that reads the screen during a call](android/src/app/blackbubble/reader/Reader.java).
- To report a problem, email **hello@sinandsarah.com** with the build number, the browser you used and the words shown under **Paused**. Please leave out chat text and provider keys. For the phone, send the build number, the phone model, and the reason Black Bubble Reader shows when you open it after a call stops.

The project code carries the [MIT licence](LICENSE). The bundled fonts have their own [licence notices](THIRD_PARTY.md).
