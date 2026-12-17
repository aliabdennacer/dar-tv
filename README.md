# Dar · Home screen for Android TV

Turns a TV with an Android TV stick (built for the Xiaomi TV Stick) into a home screen:

- **Prayer times with adhan**, using Qatar Awqaf calculation (checked against the official timetable). Also covers Umm al-Qura, Morocco (Habous), MWL and others
- Countdown to the next prayer and **iqama countdown**, plus Jumu'ah, Ramadan (Imsak and Iftar) and morning and evening adhkar reminders
- Big clock with Gregorian and **Hijri** dates and a second clock (for example Casablanca)
- **Family photo slideshow**: upload photos from your phone
- **Weather** for Qatar, with feels-like, humidity, air quality and dust
- **Google Calendar** agenda
- **Camera**: use a spare phone as an IP camera and show it in a corner or full screen
- **Messages** from your phone to the TV ("Dinner is ready 🍽️")
- Night mode (dim clock only), burn-in protection, and the dashboard can run as the **TV screensaver**
- **Rotating info card** that cycles through Calendar, Shopping list, To do, Countdowns, Word of the day (EN · AR · FR), News headlines and Football (your team's last result and next match)
- **Islamic occasions**: countdowns to Ramadan, Eid, Arafah, the Hijri new year and Ashura, plus White Days and Monday/Thursday fast reminders
- **Timed reminders** from your phone (for example "Take out the trash" at 8 pm on Sundays), with a chime
- **Sound on the TV**: Quran radio (stations from mp3quran.net), a YouTube playlist or video (paste the link; it plays in YouTube's official player as a small corner tile), white, soft and deep noise, ocean waves or a music-box lullaby, with a sleep timer. It pauses for the adhan
- **Photo dates** and "On this day" memories
- **Live design**: the background sky follows the real sun (dawn, day, sunset, then night with twinkling stars and the odd shooting star). A sun or moon travels an arc over the prayer cards, the moon shows tonight's real phase, rain and dust appear on screen when the weather says so, and the adhan screen draws a mosque illustration in gold
- **Glass design**: frosted-glass cards over soft aurora light that drifts behind them, a glowing animated edge on the next prayer, and themes (Gold, Emerald, Rose, Sapphire, or Auto, which takes its colour from the photo on screen). Live blur switches itself off on TVs that are too slow for it
- Fonts: Manrope, IBM Plex Sans Arabic and Amiri Quran (SIL Open Font Licence, included in `assets/web/fonts`)
- Animated illustrations from [Meteocons](https://github.com/basmilius/weather-icons) by Bas Milius (MIT licence, included in `assets/web/icons`)
- **Telegram bot**: family members send photos, messages, `/shop milk`, `/feed` and more to the TV from anywhere. Only chats you approve on the phone page are accepted
- **Spoken announcements**: "Asr in 10 minutes", a morning briefing (time, weather, today's events, next prayer) and spoken reminders, in Arabic or English, using the TV's own voice
- **Family log**: one tap for feed, sleep, wake, diaper or medicine. The TV shows "fed 2h 10m ago" or "sleeping 45m"
- **Ramadan mode**: switches on by itself on 1 Ramadan (or preview it any time) with an Iftar/Imsak countdown, a 5-day Imsakiya, a Taraweeh reminder and Quran khatm progress
- **Motion wake**: with IP Webcam's motion detection, the TV wakes when someone walks in and dims when the room has been empty for a while
- English and Arabic (full RTL)

## Get the app

Every push to `main` builds the APK automatically (GitHub Actions). Download **Dar-TV.apk** from the latest release on the **Releases** page.

## Install on the Xiaomi TV Stick

1. On the phone and the TV, install **Send Files to TV** (free on Google Play).
2. On the TV: **Settings → Device Preferences → Security & restrictions → Unknown sources** → allow *Send Files to TV*.
3. Send `Dar-TV.apk` from your phone to the TV, then open it on the TV and tap **Install**.
4. Open **Dar Home** from the apps row.

Updates install the same way. Your settings and photos are kept.

## Set it up

On your phone (on the same Wi-Fi), open the address shown at the bottom of the TV screen, for example `http://192.168.1.23:8765/phone`. From there you can:

- add photos, upload your adhan MP3 (and a separate Fajr adhan if you want one), and set the adhan volume
- adjust each prayer by a few minutes to match your mosque, and set iqama times
- pick the language, night hours, camera address and Google Calendar link

### Make it the screensaver (recommended)
TV **Settings → Device Preferences → Screen saver → Dar Home**. Whenever the TV is idle, the dashboard appears.

### Reliable adhan
- Power the stick from a **wall USB adapter**, not from the TV's USB port. When the TV is off, its USB port loses power and the stick turns off with it.
- Turn on **HDMI-CEC** on the TV (it may be called Anynet+, Bravia Sync, SimpLink or similar). At adhan time the app wakes the stick, and with CEC the TV usually turns on too. Test it once with *Test adhan* on the phone page.

### Camera from a spare phone
Install **IP Webcam** on an old Android phone and tap *Start server*. On the phone page, enter `http://PHONE-IP:8080/video`.
For motion wake, also turn on **Motion detection** and **Data logging** in IP Webcam.

### Telegram bot
In Telegram, open **@BotFather**, send `/newbot` and paste the token on the phone page. Each family member sends "hi" to the bot, and you approve them on the phone page.

## Remote control

| Button | Action |
|---|---|
| OK | Stop the adhan · show or hide the camera full screen |
| ◀ ▶ | Previous or next photo |
| ▼ / ▲ | Photos full screen / back to the dashboard |
| ⏯ | Stop the TV sound (radio, YouTube, noise or lullaby) |
| ⏭ / ⏮ | Next / previous YouTube track |

## Project layout

- `app/src/main/assets/web/index.html`: the TV dashboard (HTML, CSS and JS)
- `app/src/main/assets/web/phone.html`: the phone settings page
- `app/src/main/java/com/ali/dar/`: the Android side: local web server, prayer calculation, adhan alarms, screensaver

The app uses no third-party libraries. Weather comes from Open-Meteo, exchange rates from open.er-api.com, news from Al Jazeera RSS, football from TheSportsDB (free key) and Quran radio from mp3quran.net. None of them needs an API key.
