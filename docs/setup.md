# Setup guide: from installing the app to your first night

For one phone, Android or iPhone, and an Oura Ring 5. Using a second phone is optional and has [its own section](#optional-a-second-phone), but **read that before step 4**: it has to happen on the same day.

Allow about an hour, and do it when you don't need the ring for the night yet.

## Read this first
- **This is a personal project, not a product.** It has been set up once, with one Ring 5, an iPhone and a Pixel 7 Pro. Other rings are untried. On Android, only version 16 has been tried with a ring. Android 8 to 11 ask for Bluetooth in a different way, which hasn't been tried at all.
- **There is a point of no return: "Install the key" in step 4.** Until then you can go back by setting the ring up in the official Oura app again. After it, that app can't use or reset your ring, and we know of no other way to reset a Ring 5.
- **The ring then has one key, and the app makes it.** Nobody can recover it for you. If every copy is lost, no phone can read the ring again.
- **The ring also remembers which phones it was paired with.** Once it has the key, it may refuse a phone it doesn't know, even if you have the key. With only one phone, losing that phone could mean losing the ring. If you have a second phone or an old one, set it up too.
- You give up what only the official app does: its scores, new data in your Oura account, and firmware updates for the ring.

Not sure? Do steps 1 and 2 only. The demo data shows the whole app and doesn't touch your ring.

## What you need
- The ring and its charger.
- A phone with Android 8 or newer, or an iPhone with iOS 16 or newer. Set its date and time to automatic: every sync sets the ring's clock from the phone.
- A computer. Android: to build the app. iPhone: Windows or a Mac, to sign and install it.
- A password manager for the ring's key.
- iPhone only: a GitHub account and an Apple ID. A free one works, but the app then has to be [renewed every 7 days](#iphone-renew-the-app-every-7-days).

## 1. Install the app
**Android**
1. Build and install it from your own computer, as in the README under [Building](../README.md#building-android): `./gradlew :androidApp:installDebug`.
2. Make a private backup of the file that signs your builds: `.android/debug.keystore` in your user folder. A new version only installs over the old one if it's signed with the same file.

Don't use the APK that GitHub Actions builds for a real ring. Each of those is signed with a different key, so you couldn't update it without uninstalling the app, and that deletes the ring's key.

**iPhone**
1. Fork this repository on GitHub. In your fork, open Actions. If GitHub asks, enable workflows for your fork first. Then choose ios → "Run workflow", and download `ios-build` when it's done.
2. Install the `.ipa` with a sideloading tool, and trust it on the iPhone: [docs/ios.md](ios.md#installing-on-the-iphone-from-windows) has the steps.

## 2. Look around with demo data
An Android debug build starts with made-up data. On the iPhone, switch on Device → "Demo data". When you're done, switch it off.

## 3. Reset the ring in the official app
The reset erases whatever the ring hasn't synced yet. You can still go back to the official app after it, until step 4 installs the key.

- [ ] Put the ring on its charger, open the Oura app and wait until it has synced. Then menu → Settings → "Back up all data".
- [ ] Take the ring off the charger. In the Oura app: menu → My Devices → "Factory reset". It worked when the app shows "Connect your Oura Ring".
- [ ] **Stop there. Don't set the ring up again in that app**, or it gets Oura's key and needs another reset.
- [ ] Uninstall the Oura app from every phone that has it.
- [ ] In the phone's Bluetooth settings, forget every "Oura" ring entry. **Never do that once the ring has its key.**
- [ ] Put the ring back on its charger, next to the phone.

## 4. Pair the ring
Using a second phone too? Read [that section](#optional-a-second-phone) now.

- [ ] In The One Ring: Device → "Pair ring". Tick the four points and tap "Find my ring".
- [ ] Allow Bluetooth if the phone asks. Android 12 and newer call it nearby devices. Android 11 and older ask for location instead, and Location must be switched on. Tap **Pair** when the pairing request appears.
- [ ] The app asks "Install a new key on ring …?" and shows the last 4 characters of the ring's serial number. Nothing has changed on the ring yet. **Tap "Cancel"**: this question alone doesn't prove that the phone is paired, and the ring may lock out an unpaired phone once it has a key.
- [ ] **Check the pairing. Go on only if all three are true:**
  1. The phone showed a pairing request, and you tapped Pair.
  2. Its Bluetooth settings list the ring as a paired device: a new entry that wasn't there after step 3. The charging case doesn't count, and the ring may show another name than before.
  3. Device → Diagnostics → "Test connection" says "Connected to ring …" with the same last 4 characters, **without a new pairing request**. Any other answer is a fail, even if it says "expected".
- [ ] If one of them isn't true, **don't install a key**. The ring still has none, so you can try "Pair ring" again, or set the ring up in the official app and stop here.
- [ ] All three true? Open "Pair ring" again, tick the four points and tap "Find my ring". No pairing request should come up this time. If one does, tap "Cancel" at the question and check again.
- [ ] Tap **"Install the key"**. This is the point of no return. Keep the app open and the screen on until it's done.

**From now on, don't delete the app:** until step 5 is done, the only copy of the key is on this phone.

### If installing the key stops halfway
- **It says "Nothing was sent to the ring":** tap "Try again".
- **It offers "Try a sync":** tap that first, because the ring may already have the key. Whatever the sync says, open "Pair ring" again afterwards. It shows the key: do step 5 now.
- **The sync said "The ring doesn't accept this phone's key":** once the key is saved, sync once more. If it says the same, open "Pair ring", tick the points and tap "Find my ring". The question must now say "Install **this phone's saved key** …". If it says "a new key", stop. If this second try ends the same way, stop too.
- **"Is it factory-reset?"** on that page is no reason to reset the ring.

## 5. Save the key, right away
- [ ] Tap "Copy" and paste the key into your password manager. On the iPhone, the copy expires after 10 minutes.
- [ ] Check that the saved entry has all 32 characters. Only then tap "I've saved it".

Don't take a screenshot of the key, and don't send it to anyone. That includes chats with an AI.

## 6. First sync and measurements
- [ ] Tap "Sync now". The first sync brings little, because the ring was just erased.
- [ ] Device now says "Measurements off": a ring doesn't measure daytime heart rate and blood oxygen by itself after a reset. "Enable" switches them on. It changes a setting on the ring and uses more of its battery.
- [ ] Sync once more. It should say "Measurements on".
- The "Step data" card below it has its own "Enable". You can leave it off: the app doesn't use that data yet. With this app, it has been switched on once on a real ring, and never off.
- [ ] Optional: Device → "Your details", for calories that fit you.

## 7. The first night
Wear the ring, and open the app in the morning. It syncs when you open it. If nothing happens, tap "Sync now" with the ring on its charger.

- The night shows up under Sleep. If the ring sends no sleep stages, the app estimates them and says so.
- Your usual ranges and the Recharge score compare a night with at least 5 earlier ones, so they take about a week. Until then the app says what is missing.

## Keep it working
- **Sync every day.** Oura says that a Ring 5 [stores up to three days](https://support.ouraring.com/hc/en-us/articles/360025428394). After a longer break, expect a gap. Device → "Reminders" can send a notification when no sync has worked for about two days.
- **Install every new version over the old one.** Never uninstall the app or clear its data: that deletes your history and, on Android, the key. On the iPhone the key may go too.
- **Never remove the ring in the phone's Bluetooth settings.** It may not let the phone back in.
- **Never reset the ring to fix a problem.**
- **Android:** open the app now and then. After a few months without use, Android can [take away its permissions and stop its background sync](https://developer.android.com/topic/performance/app-hibernation). Your data stays.
- **iPhone:** leave Background App Refresh on and don't swipe the app away, or it can't sync by itself. iOS decides when it does, and we haven't seen it work on an iPhone yet, so open the app every day. [More](ios.md#background-sync).
- **"Export data"** on Device saves your history as a file. It doesn't include the key, and the app can't load the file again.

### iPhone: renew the app every 7 days
With a free Apple ID, the app stops opening after 7 days. It isn't removed, and your data and key should still be there. Install it again over the old one, with the same Apple ID and the same app ID, and it opens again. [docs/ios.md](ios.md#when-the-app-expires) has the details and how to automate it. If Device → "Reminders" shows a date, the app can also remind you about two days before it. Open the app once after renewing it, so that the reminder moves too.

**Going away for more than a week?** Renew the app on the day you leave. If you have a second phone with the key, take that one too.

## Optional: a second phone
The ring only lets in new phones freely until it has a key. So **pair both phones before you install the key on one of them**:

1. Do steps 1 to 3 for both phones.
2. Do step 4 on both phones, one after the other, up to the three checks after "Cancel". If one phone can't find the ring, turn Bluetooth off on the other meanwhile.
3. If a phone fails the checks, don't install a key on either.
4. Tap "Install the key" on **one** phone only, and save the key (step 5).
5. On the other phone: Device → Ring key → "Import". Enter the key from your password manager, with the ring on its charger next to that phone. Then sync.

Each phone reads the ring for itself and keeps its own history. They don't share it.

The [pairing day checklist](pairing-day.md) is the record of how this was done the first time.

## If something goes wrong
| What you see | What to do |
|---|---|
| The ring isn't found | Ring on its charger, Bluetooth off and on, open the app again. Only one phone can talk to the ring at a time |
| "The ring didn't let this phone in" **before** you installed the key | Accept the pairing request. If there was none, forget the ring in the Bluetooth settings, wait 15 seconds and try again |
| The same **after** you installed the key | Don't forget the ring and don't reset it. Put it on its charger, turn Bluetooth off and on, and sync again |
| "The ring doesn't accept this phone's key" | Sync once more, with the app closed on any other phone. If it says the same, see [below](#the-ring-doesnt-accept-this-phones-key). **Don't import anything yet** |
| The app was removed or its data is gone | Install it again on the same phone, then Device → Ring key → "Import". Don't use "Pair ring": that makes a new key, which the ring won't take. Importing should work, but nobody has tried it |
| The phone is lost or broken | Use your second phone. Without one, install the app on a new phone and import the key. The ring may refuse a phone it was never paired with, and nobody has tried it |

### The ring doesn't accept this phone's key
Importing a key replaces the one on the phone for good, so first be sure which phone has the right one.

- **Only this phone installed the key** (and you never imported one here or reinstalled the app): its own key is the one that was sent to the ring. **Never import over it.** If installing stopped halfway, follow [step 4](#if-installing-the-key-stops-halfway). Otherwise compare it with your saved copy: Device → Ring key → "Back up". If they differ, save this phone's key as a **second** entry and keep both. Then stop, and write down the exact text on the screen (never the key).
- **You imported the key on this phone:** the entry may have a typing mistake. Compare it with the key on the phone that installed it (Device → Ring key → "Back up" there), and import that one here again. No such phone any more, or the app was reinstalled on your only phone? Compare it with your password manager, and import that entry again. If you used "Pair ring" after reinstalling, the phone made a new key: save that one as a **second** entry first, then import the older one.
- **You tapped "Install the key" on both phones:** each phone made its own key, and the ring has at most one of them. Save both keys as **separate** entries and delete neither. Then sync each phone, with the app closed on the other. The phone that syncs has the right key: **never import over that one**. Import its key on the other phone and tap "Replace the key". If neither phone syncs, import nothing and stop.

Never throw away a key until a sync has worked with the other one.
