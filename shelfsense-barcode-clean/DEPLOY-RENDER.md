# Put ShelfSense online with Render (free)

You need two free accounts: GitHub and Render. Do the parts in order.

## Part A: put the project on GitHub
1. On github.com click **+** > **New repository**. Name it `shelfsense`, choose **Private**, click **Create repository**.
2. Click **uploading an existing file**.
3. Drag these into the page: the `src` folder, `database` folder, `pom.xml`, `Dockerfile`, `.dockerignore`, `.gitignore`, `README.md`.
   **Do NOT upload** the `data` folder (your real users) or the `target` folder.
   (If GitHub says there are too many files, upload `src` in two or three smaller batches.)
4. Click **Commit changes**.

## Part B: make the online database
1. On render.com sign up (you can use your GitHub account).
2. Click **New +** > **PostgreSQL**. Name: `shelfsense-db`. Instance type: **Free**. Remember the **Region**. Click **Create Database**.
3. When it is ready, copy the **Internal Database URL**. It looks like `postgresql://user:password@dpg-xxxx/shelfsense_db`.

## Part C: make the website
1. Click **New +** > **Web Service** and connect your `shelfsense` GitHub repository.
2. Language / runtime: **Docker**. Instance type: **Free**. Region: the **same** as the database.
3. Open **Advanced** > **Environment Variables** and add four:
   - `DATABASE_URL` = the Internal Database URL you copied
   - `SHOW_ERRORS` = `never`
   - `H2_CONSOLE` = `false`
   - `SECURE_COOKIES` = `true`
4. Click **Create Web Service**. The first build takes several minutes. Watch the logs.
5. When it says the service is live, open the `https://....onrender.com` address at the top of the page.

## After it is live
- Register your shop on the live site. The online database starts empty, your local data is not copied.
- If nobody visits for a while the free site goes to sleep. The next visit is slow, then it is fast again.
- The free database expires after a limited time. Check the date Render shows on the database page.

## If something fails
- **Build failed:** open the build log and copy the last 30 lines.
- **App starts then stops:** open the **Logs** tab and look for the first line with `ERROR` or `Caused by`.
- **Cannot connect to database:** check `DATABASE_URL`, and that the web service and database are in the same region.
