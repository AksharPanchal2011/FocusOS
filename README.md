<img src="docs/hero.webp" width="100%" alt="FocusOS. Your phone, on your side. The name rises behind snowy peaks at night, above two warm cabins.">

I built FocusOS for one very specific person: **Class 10 me.** It turns an Android phone or tablet into a place to study for board exams, and quietly keeps everything else out.

**[Download](../../releases/latest)** &nbsp;·&nbsp; Android 11 or newer &nbsp;·&nbsp; [Make it yours](#make-it-yours) &nbsp;·&nbsp; [Under the hood](#under-the-hood)

<br>

<img src="docs/launcher.webp" width="100%" alt="Not just an app. A home. The FocusOS home screen on a phone and a tablet.">

A full launcher: dock, extra pages, drag and drop, and an app library that sorts itself. App icons are redrawn as frosted glass, so the whole screen matches. The wallpaper is any photo you like.

<br>

<img src="docs/focus.svg" width="100%" alt="Ninety minutes. One full moon. A moon that fills as the study block goes on.">

<br>

<img src="docs/blocked.svg" width="100%" alt="Not now, distractions. App icons fly in and bounce off.">

Calls, SMS and alarms always get through. Ending a block early needs a parent's PIN.

<br>

<img src="docs/day.webp" width="100%" alt="A plan with reasons, one neat Hindi page a day, and music with no scrolling.">

On weekends it plans a full paper at 10:30, the same time as the real board exam.

<br>

<img src="docs/papers.webp" width="100%" alt="Every paper. Every mark. Past papers, mistake cards and a weekly review.">

Mistake cards return after 1, 3 and 7 days. Papers are sorted on the device, by subject, year and set.

<br>

## Make it yours

FocusOS is built around my subjects and my 2027 exams. Change these first:

| What | Where |
|---|---|
| **Exam dates** | [`Exams.kt`](app/src/main/java/com/focusos/app/data/Exams.kt) |
| **Subjects** | [`Model.kt`](app/src/main/java/com/focusos/app/data/Model.kt) |
| **How a day is planned** | [`Planner.kt`](app/src/main/java/com/focusos/app/data/Planner.kt) |
| **Name, sleep, block length** | Settings, inside the app |

## Under the hood

Kotlin and Jetpack Compose, about 8,700 lines. The built-in snowy valley, the moon and the sunrise are all drawn in code.

| Folder | What's inside |
|---|---|
| [`launcher/`](app/src/main/java/com/focusos/app/launcher) | Home screen, app library, icons, wallpaper |
| [`block/`](app/src/main/java/com/focusos/app/block) | App lock, focus timer, music, reminders |
| [`data/`](app/src/main/java/com/focusos/app/data) | Planner, exams, paper sorter, saved progress |
| [`ui/`](app/src/main/java/com/focusos/app/ui) | Every screen inside the app |
| [`widget/`](app/src/main/java/com/focusos/app/widget) | Android widgets |

**Build it:** open the folder in Android Studio with SDK 35 and JDK 17. To sign a release, add a `keystore.properties` file with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`.

**Privacy:** the app lock uses Android's accessibility service to see which app is open, not what's on the screen. Plans, marks and mistakes stay on the device, and in your Android backup if that's turned on.

<sub>Set in Archivo, DM Sans and Instrument Serif. Radio by [SomaFM](https://somafm.com), which is listener-supported.</sub>
