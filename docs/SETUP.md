# Setup: from the zip to an app on your phone

You do this once. After that, every change I give you is: paste files, commit, push, wait a few minutes, install.
Nothing here costs money.

## A. Put the files in the project (2 minutes)
1. Unzip `sitetrack-m1.zip`.
2. Copy everything inside it into your `SiteTrack` folder (`C:\Users\pc\OneDrive\Documents\GitHub\SiteTrack`).
   If Windows asks, choose **Replace the files in the destination**.
3. Open GitHub Desktop. You will see a list of changed files. Type a summary such as `M1: workers, sites, attendance, Android app`, click **Commit to main**, then **Push origin**.

## B. Let GitHub publish the backend automatically (10 minutes, once)
The backend runs on your free Cloudflare account. GitHub needs permission to publish to it.
1. Cloudflare dashboard -> your profile icon (top right) -> **My Profile** -> **API Tokens** -> **Create Token**.
2. Use the template **Edit Cloudflare Workers**, then click **Add more** and add the permission **Account -> D1 -> Edit**. Continue and **Create Token**. Copy the token (you see it once).
3. Still in Cloudflare, open **Workers & Pages** and copy your **Account ID** (shown on the right side).
4. GitHub -> your `SiteTrack` repository -> **Settings** -> **Secrets and variables** -> **Actions** -> **New repository secret**. Make two:
   - Name `CLOUDFLARE_API_TOKEN`, value: the token from step 2
   - Name `CLOUDFLARE_ACCOUNT_ID`, value: the Account ID from step 3
5. GitHub -> **Actions** tab -> **Deploy backend** -> **Run workflow**. A green tick means the backend is live.
   Check it: open `https://labour-api.lazydevs.workers.dev/health` in a browser. You should see `{"ok":true,...}`.

## C. Get the Android app (5 minutes)
1. GitHub -> **Actions** -> **Build Android app**. It starts by itself after your push; it takes about 5 to 8 minutes.
   - If it shows a red cross, click it, copy the red error lines and send them to me. I will fix it.
2. When it is green, open the repository's **Releases** page (right side of the main page) -> **SiteTrack Android (latest build)**.
3. On your phone, open that page in the browser (log in to GitHub if asked) and tap **SiteTrack.apk**. Android will ask to allow installs from your browser; allow it for this one install.
4. Updating later: install the new `SiteTrack.apk` on top. Your data stays.

## D. Create your business and sign in (3 minutes)
The platform creates an organisation for each contractor. Tell me the business name and I will create it and give you the
owner code. In the app: choose the language, tap **Continue**, type the code and your name.

## If something goes wrong
Send me a screenshot or the red error text from the Actions tab. You never need to type commands.
