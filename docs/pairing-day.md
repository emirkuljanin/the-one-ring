# Pairing day checklist

> **Done on 2026-12-23. Don't repeat any of these steps**, least of all the reset: the ring now has our key. The list stays as a record. Only ["If something goes wrong"](#if-something-goes-wrong) still applies.

One evening, in this order: reset the ring in the official app, let both phones bond with it, install the key from the iPhone, and import that key on the Pixel. The reasons are in [ADR 0004](adr/0004-ring-safety-pairing-and-key.md). Allow about an hour.

**The point of no return is step 10.** Until then you can go back by setting the ring up in the official app again. After it, that app can't use or reset the ring. Oura documents no way to reset a ring without its app, and the dock trick known from the Ring 4 is untested on a Ring 5. The way back would be a reset command in our own app, which doesn't exist and needs its own decision.

## A. Before the reset (nothing changes yet)
- [ ] **1. The newest version is on both phones** and opens. If the iPhone build isn't ready, stop here: the ring keeps working with the official app.
- [ ] **2. A password manager is ready** on the iPhone, and preferably on the Pixel too. The ring's key is the only one there is.
- [ ] **3. Date and time are set automatically** on both phones. Every sync sets the ring's clock from the phone.
- [ ] **4. Save the old data.** Ring on its charger, open the Oura app and wait for the sync. Then menu (top left) → Settings → "Back up all data". Whatever isn't synced is erased by the reset.

## B. Reset the ring (official app)
- [ ] **5. Factory reset.** Take the ring off the charger and lay it on a flat surface. Oura app: menu (top left) → My Devices → "Factory reset". It worked when the app shows "Connect your Oura Ring".
  - **Don't tap "Continue" or set the ring up again there.** That gives the ring Oura's key, and you would have to reset it once more.
- [ ] **6. Remove the official app's traces.** Uninstall it on every phone that has it. In the Bluetooth settings of each phone, forget every "Oura" ring entry (the charging case may stay). Then put the ring back on its charger, next to both phones.

## C. Bond both phones (before any key is installed)
The ring only accepts new phones freely until it has a key, so both must be done here.
- [ ] **7. iPhone:** The One Ring → Device → "Pair ring". If it shows demo data, tap "Turn off demo data". Tick the four points and tap "Find my ring". Allow Bluetooth if iOS asks for it, and tap **Pair** when the pairing request appears. It now asks "Install a new key on ring …?" **Stop there and leave it open.** If the page is gone later, repeat this step: nothing has changed on the ring.
- [ ] **8. Pixel:** the same steps. Allow the nearby devices permission if Android asks for it, and tap **Pair** right away when the pairing request appears. It shows the same question with the same last 4 characters. **Don't install a key here.** Leave it open.
  - **Only before step 10**, if it says "The ring didn't let this phone in": forget the ring in that phone's Bluetooth settings, check that it's on its charger, wait 15 seconds and try again. **After step 10, never do this:** the ring may not let that phone back in.
  - The Pixel can't find the ring: turn Bluetooth off on the iPhone meanwhile, and on again before step 9.
- [ ] **9. Check both bonds. This is the gate:** the install question alone doesn't prove that a phone is bonded, and an unbonded phone is locked out once the ring has a key. Go on only if all three are true **on each phone**:
  1. It showed a pairing request in step 7 or 8, and you tapped Pair.
  2. Its Bluetooth settings list the ring as a paired device: one entry that wasn't there after step 6. The charging case doesn't count, and the ring may show another name than before.
  3. Tap "Cancel" on the install question (nothing has been sent; the "Device" tab alone only brings the question back). Then Device → Diagnostics → "Test connection" says "Connected to ring …" with the same last 4 characters, **without a new pairing request**. Any other answer is a fail, even if it says "expected".
  - To get the question back, go back from Diagnostics (swipe from the left edge on the iPhone, or close and reopen the app) and repeat step 7 or 8. No pairing request should come up this time.
  - **If one phone fails, don't install a key on either phone.** The ring still has no key, so you can try again, or set it up in the official app and stop for tonight.

## D. Install the key (iPhone only)
- [ ] **10. iPhone: "Install the key".** The app saves the key on the iPhone first and only then sends it.
  - Keep the app open and the screen on until it's done. **Never delete the app now**, because the key is only on this iPhone.
  - **It says "Nothing was sent to the ring":** use "Try again".
  - **It offers "Try a sync": tap that first**, because the ring may have taken the key already. The result is on Device:
    - The sync works: the ring has the key. Open "Pair ring" again. It shows the key for step 11.
    - "The ring doesn't accept this phone's key": sync once more. If it says the same, open "Pair ring", back up the key (step 11), tap "Later", then open "Pair ring" again and repeat step 7. The question must now say "Install **this phone's saved key** …". If it says "a new key", stop. If the second try ends the same way, stop too and write down the texts.
    - Any other problem: ring on its charger, then sync again.
  - "Is it factory-reset?" on that page is no reason to reset the ring.
- [ ] **11. Back up the key at once.** Copy it into the password manager (the copy expires after 10 minutes) and check that the saved entry has all 32 characters. Only then tap "I've saved it". No screenshots, and don't send the key to anyone, not in a chat with an AI agent either.
- [ ] **12. iPhone: "Sync now".** Device should show the sync as done. The first one brings little data, because the ring was just erased.

## E. Give the Pixel the key
- [ ] **13. Pixel: "Import a key"** on the page left open in step 8. Paste or type the key from the password manager and tap "Import", then "Done". Keep the ring on its charger next to the Pixel, because the app looks for it first.
  - If the page is gone, use Device → Ring key → "Import", **not** "Pair ring".
- [ ] **14. Pixel: sync once.** From now on it also syncs by itself every few hours. Each phone reads the ring's history for itself, so this shouldn't take anything away from the iPhone. It hasn't been tried with two phones.
  - If this sync works, the key in your password manager is proven right.
  - "The ring doesn't accept this phone's key": close the app on the iPhone and sync once more. Then compare the saved key with the iPhone's (Device → Ring key → "Back up") and import it again. Don't pair and don't reset, whatever the message suggests.

## F. Switch the measurements on (needs its own yes)
After a reset the ring doesn't measure daytime heart rate and SpO2 by itself. The owner ran "Enable" on 2026-12-23, and Device said "Measurements on" the next day.
- [ ] **15.** Device shows "Measurements off" after a sync. Decide about "Enable" separately, on one phone only. Sync afterwards: it should say "Measurements on".
- [ ] **16.** Wear the ring tonight and sync in the morning. The first night should show up under Sleep. The usual ranges and scores need more nights.

## If something goes wrong
- **The ring isn't found:** ring on its charger, Bluetooth off and on, open the app again. Only one phone can talk to the ring at a time.
- **Renewing the iPhone app** (a free Apple ID's install stops opening after 7 days): install the new version over the old one, with the same Apple ID and the same tool. Never delete the app first.
- **"Install the key" tapped on the Pixel by accident:**
  - *Before step 10*, and the Pixel asks to back up the key: the Pixel's key is now the real one. Don't install on the iPhone. Swap the roles: back up the key on the Pixel and import it on the iPhone.
  - *After step 10, and the iPhone has synced since:* the ring keeps the iPhone's key. Don't save the key the Pixel shows, and never overwrite the saved entry. On the Pixel use Device → Ring key → "Import", enter the saved key and tap "Replace the key".
  - *In every other case*, import nothing yet and follow the setup guide: [The ring doesn't accept this phone's key](setup.md#the-ring-doesnt-accept-this-phones-key).
- **After step 10, never remove the ring in a phone's Bluetooth settings.** The ring may not let that phone back in.
- **After step 10, never reset the ring as a fix.** Write down the exact text on the screen instead (never the key).
