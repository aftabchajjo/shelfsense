-- ShelfSense database design (reference copy).
-- You do NOT need to run this: the app creates these tables by itself the first time it starts.
-- Database file: data/store.mv.db   (H2, stored on your own computer)

CREATE TABLE users (
    id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
    shop_name            VARCHAR(255),
    email                VARCHAR(255) UNIQUE,
    password_hash        VARCHAR(255),      -- scrambled with BCrypt, can never be read back
    security_question    VARCHAR(255),      -- used by "Forgot password"
    security_answer_hash VARCHAR(255),      -- also scrambled
    failed_attempts      INT DEFAULT 0,     -- wrong passwords / answers in a row
    locked_until         TIMESTAMP,         -- set for 15 minutes after 5 wrong tries
    alert_days           INT DEFAULT 3      -- warning window in days before expiry
);

CREATE TABLE items (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT,                     -- which shop owns this item
    name        VARCHAR(255),
    category    VARCHAR(255),
    barcode     VARCHAR(255),               -- EAN / UPC barcode printed on the pack (optional)
    qty         DOUBLE,                     -- how many (decimals allowed for kg and litre)
    unit        VARCHAR(255),               -- pcs, kg or litre
    cost        DOUBLE,                     -- purchase price per unit (what the shop paid)
    selling_price DOUBLE,                   -- MRP / selling price per unit
    location    VARCHAR(255),
    expiry_date DATE,
    status      VARCHAR(255),               -- active / consumed / wasted / donated
    closed_at   DATE,                       -- the day it was sold, wasted or donated
    seen_state  VARCHAR(255)                -- alert level the owner has already read
);

CREATE TABLE stock_events (                 -- the stock diary: every sale, waste and donation
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT,
    item_id     BIGINT,                     -- the item this record belongs to
    item_name   VARCHAR(255),
    category    VARCHAR(255),
    event_type  VARCHAR(255),               -- SOLD / WASTED / DONATED
    qty         DOUBLE,                     -- how many (decimals allowed for kg and litre)
    unit        VARCHAR(255),               -- pcs, kg or litre
    revenue     DOUBLE,                     -- money received (SOLD only)
    cost_value  DOUBLE,                     -- what the units cost the shop
    event_date  DATE
);

-- ---------- handy queries ----------
-- Open http://localhost:8080/h2-console while the app is running.
--   JDBC URL: jdbc:h2:file:./data/store;AUTO_SERVER=TRUE    User: sa    Password: (empty)

SELECT id, shop_name, email FROM users;                                  -- registered shops (passwords are hidden hashes)
SELECT name, quantity, expiry_date, status FROM items ORDER BY expiry_date;
SELECT status, COUNT(*) AS batches, SUM(quantity) AS units FROM items GROUP BY status;
