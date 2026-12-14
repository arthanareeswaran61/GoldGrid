# Gold Grid — Android app for iFOREX limit-order grids

Opens the iFOREX web platform inside the app. You log in yourself, set the
grid, and tap **Start**. The app fills in (and, if you allow it, submits)
buy limits below and sell limits above the current Gold price, each with a
stop loss and take profit.

## Get the APK (no software to install)

1. Sign up / log in at https://github.com (free).
2. Top-right **+** → **New repository** → name it `GoldGrid` → **Create repository**.
3. On the new repo page click **uploading an existing file**.
   Unzip `GoldGrid.zip` on your PC and drag **everything inside the GoldGrid
   folder** (including the `.github` folder) into the upload box → **Commit changes**.
4. Open the **Actions** tab. A "Build APK" run starts by itself (about 3–5 minutes).
   When it shows a green tick, open the repo's **Releases** (right-hand side of the
   repo home page) → **Gold Grid - latest build** → download **GoldGrid.apk**.
   Open that page on your phone to download straight to it.
5. On the phone, open the downloaded file and allow "Install unknown apps" for your
   browser/file manager when Android asks.

**If the Actions tab shows no run:** the `.github` folder was probably skipped
during upload (some computers hide folders starting with a dot). Fix: in the repo
click **Add file → Create new file**, type the name
`.github/workflows/build.yml`, paste the contents of that file from the zip, and
click **Commit changes**.

**If a build fails:** open the failed run, copy the red error text, and send it
to Claude to fix.

## Using the app

1. Log in to iFOREX in the page at the bottom (pinch to zoom).
2. In **Settings** choose **Demo account** or **Real money** (Real asks you to type
   REAL to confirm). The app refuses to run if the DEMO ACCOUNT badge on the page
   doesn't match your choice.
3. Set orders per side, ounces, gap, first-order offset, stop loss, take profit.
4. Leave **Dry run** ticked the first time: it fills every order but submits none,
   so you can watch it work. Untick it to really place orders.
5. **Ask me before each order** shows a Submit / Skip / Stop all box per order.

### Safety checks
- Stops if iFOREX moves an entry (it does this when an order is closer than about
  $4 to the market) — raise "First order offset" and start again.
- Before each submit it checks the stop-loss popup is on the right side (Buy/Sell).
- After each submit it reads the "Limit Order added" popup and stops if the
  direction, entry, SL or TP differ from the plan.

### Notes
- Margin: each order needs margin. If your balance only covers one open position,
  later orders may be rejected once one fills.
- iFOREX may change its website; if the app reports it can't find a button or box,
  the element names in `app/src/main/assets/grid.js` need updating.
- Check iFOREX's terms about automated trading before using real money.
  This is a tool, not financial advice.
