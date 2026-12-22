# Donut Tracker (Fabric, Minecraft 1.21.11)

Client-side mod with:

- **Text overlays** – put any text on your screen, change its colour, size, shadow/background, and drag it wherever you want.
- **Profit/loss tracker** for DonutSMP – reads your money and shows how much you've made or lost this session.
- **Sessions** – every session is saved with its date, length and profit/loss; you can browse history, delete sessions, or add past ones by hand.

## Build

You need **JDK 21**.

1. Open this folder in IntelliJ IDEA (it imports the Gradle project), or run `gradle build` in a terminal.
   (If you want a wrapper script: `gradle wrapper --gradle-version 9.2.0`.)
   Easiest: push the project to GitHub; the included workflow builds the jar for you (Actions tab > Artifacts).
2. The jar is in `build/libs/donut-tracker-1.0.0.jar` (not the `-sources` one).
3. Put it in your `.minecraft/mods` folder together with **Fabric Loader** and **Fabric API** for 1.21.11.

## Use

Press **Right Shift** in game (rebind under Controls > Donut Tracker) to open the GUI.

### The GUI (Right Shift) - four tabs
All times and dates are shown in GMT+13.

**Overlay** - put text on your screen.
- The list on the left holds your texts (scroll it with the mouse wheel); **Add** / **Delete** manage them.
- Type the text, pick a colour (swatches or a hex code like `FF8800`), toggle Visible / Shadow / Background / Rainbow, resize with `-` `+`.
- **Move on screen** opens a drag editor: drag with the mouse, arrow keys nudge (Shift = 10px), scroll to resize, Esc when done.
- Live tags for any text: `{profit}` (this session), `{total}` (all sessions), `{balance}`, `{session}` (timer), `{received}`, `{sent}`.
- "Green / red by profit" colours the text green when you're up and red when you're down.

**Overview** - graph of your total money made over time (running total across all sessions).
- "Total Made" shows the total for the selected dates.
- Click the **Date** pill to cycle: All time, Today, Last 7 days, Last 30 days.

**Sessions** - list of every session with its profit/loss (scroll with the mouse wheel).
- The graph shows the latest session by default; click any session to show its graph instead.
- **Delete session** removes the selected one (a live session can't be deleted).

**Settings** - everything else: Track /pay from chat, Count tax, Auto session, Start/Stop/Reset session, Only on DonutSMP, scoreboard word, manual win/loss, set balance, and adding a past session by hand.

### Automatic /pay tracking (like Gambler Plus)
With **Track /pay from chat** ON (default), the mod reads DonutSMP's payment messages:
- `Steve paid you $ 7.4M`, `You were paid $ 60K by Steve`, `You were paid $ 4.8M while you were away` add to your session.
- `You paid Steve $ 6M (+$ 120K tax)` subtracts from it (the tax counts too unless you turn **Count tax** off).
- Profit = received - sent, for this session and for your all-time total. No typing needed.
- Only server messages count; a player typing a fake "paid you" line in chat is ignored.
- Amounts are the rounded ones DonutSMP prints (e.g. `7.4M`).
- The Settings tab shows the last payment it saw, so you can check it's working. If it never updates, the server's wording differs - send me the exact chat line.
- Turn it OFF to go back to profit = balance change (reads the scoreboard).

## Good to know

- Profit is simply *balance now − balance at session start*, so it counts everything that changes your money (selling, buying, /pay, gambling), not just gambling.
- If the scoreboard shows abbreviated numbers (e.g. `1.25M`), changes smaller than the rounding won't show up.
- Settings and sessions are saved in `.minecraft/config/donuttracker.json`.
- I couldn't test this against a live DonutSMP or compile it against Minecraft in my environment, so the balance-reading format (scoreboard line / `/bal` chat message) is the part most likely to need a tweak.
