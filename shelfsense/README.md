# ShelfSense: Food Waste Reduction & Expiry Management System

A web app for local general stores. Record food items, watch expiry dates, get alerts and keep a
clean stock list to reduce food waste.

**Built with:** Java 17+, Spring Boot 3, Thymeleaf (HTML pages), Spring Security (login), Spring Data JPA, H2 database, HTML/CSS/JavaScript.

## Run it (Windows + VS Code)
1. Install **JDK 17 or newer** and, in VS Code, the **Extension Pack for Java**.
2. File → **Open Folder** and choose the folder that contains `pom.xml`.
3. Press Ctrl+Shift+P, run `Java: Clean Java Language Server Workspace`, choose **Restart and delete**.
4. Wait until the spinning icon at the bottom stops. The first time it downloads libraries (needs internet, 5-10 minutes).
5. Open `src/main/java/com/expirytrack/ExpiryTrackApplication.java` and click the small **Run** above `main`.
6. When the console says **Started ExpiryTrackApplication**, open **http://localhost:8080** in your browser.

Stop it with the red square. Run **only one copy at a time**.

## Features
- Shop registration and login (passwords scrambled, wrong-password lock, security-question password reset)
- Inventory with colour-coded expiry status, search, category filter and "stock at risk" in rupees
- Batches: the same product with different expiry dates is named b1, b2, b3 by expiry; "+ Batch" shortcut
- Alerts page with unread count and WhatsApp share
- Quick add: suggestions from earlier products, quick expiry buttons, quantities in pieces, kg or litres
- Edit and delete
- Sell, waste or donate a chosen number of units; revenue and loss are recorded
- Analytics: revenue, margin (MRP minus purchase price), loss, units by category and batch, gain or loss if sold or not, a separate Donated / Used page
- Each shop only sees its own data

## Project map
```
pom.xml                         libraries the project needs
src/main/java/com/expirytrack/
  config/                       login and security rules
  controller/                   what happens when a page is opened or a form is sent
  model/                        User and Item (the database tables as Java classes)
  repo/                         database access
src/main/resources/
  templates/                    HTML pages
  static/                       style.css and script.js
  application.properties        settings (port, database)
database/schema.sql             table design and handy SQL queries
data/                           the database file appears here after the first run
```

## Database
H2 stores everything in `data/store.mv.db` on your own computer. It is created by the app, so you do not install anything.
To look inside it: open http://localhost:8080/h2-console while the app runs (JDBC URL `jdbc:h2:file:./data/store;AUTO_SERVER=TRUE`, user `sa`, empty password).

## If something goes wrong
- **"Port 8080 already in use" or "Database may be already in use":** an old copy is still running. Press the red square, or restart the laptop.
- **Page looks old or broken:** delete the `target` folder, run the Clean Workspace command from step 3, run again, then Ctrl+F5 in the browser.
- **Chrome fills in your saved password:** use an Incognito window, or delete the saved `localhost` password in Chrome settings.

## Hosting
See `DEPLOY-RENDER.md` for putting the site online with Render. The `Dockerfile` and `HostedDatabaseConfig` make it work there.
