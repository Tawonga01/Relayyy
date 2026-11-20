package org.busrelay;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

final class OutboxDb extends SQLiteOpenHelper {
    private static final String DB_NAME = "bus_relay_outbox.db";
    private final Context appContext;
    private static final long SENT_TTL = 7L * 24 * 3600 * 1000;
    OutboxDb(Context c) { super(c, DB_NAME, null, 2); appContext = c.getApplicationContext(); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE outbox (id TEXT PRIMARY KEY, payload TEXT NOT NULL, notif_key TEXT, signature TEXT, endpoint TEXT NOT NULL, received_at INTEGER NOT NULL, attempts INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE sent (id TEXT PRIMARY KEY, sent_at INTEGER NOT NULL)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE outbox ADD COLUMN endpoint TEXT NOT NULL DEFAULT ''");
            // Pin v0.5 pending messages to the endpoint they were queued for.
            // Never silently redirect old queued messages to a new group's URL.
            String legacy = RelayConfig.legacyEndpoint(appContext);
            if (RelayConfig.validHttps(legacy))
                db.execSQL("UPDATE outbox SET endpoint=? WHERE endpoint=''",
                    new Object[]{legacy});
        }
    }

    synchronized boolean add(String id, String payload, String notificationKey,
                             String signature, String endpoint) {
        if (!RelayConfig.validHttps(endpoint)) return false;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            try (Cursor c = db.rawQuery("SELECT 1 FROM sent WHERE id=?", new String[]{id})) {
                if (c.moveToFirst()) { db.setTransactionSuccessful(); return false; }
            }
            ContentValues row = new ContentValues();
            row.put("id", id); row.put("payload", payload); row.put("notif_key", notificationKey);
            row.put("signature", signature); row.put("endpoint", endpoint);
            row.put("received_at", System.currentTimeMillis());
            boolean inserted = db.insertWithOnConflict("outbox", null, row, SQLiteDatabase.CONFLICT_IGNORE) != -1;
            db.setTransactionSuccessful();
            return inserted;
        } finally { db.endTransaction(); }
    }
    synchronized Item next() {
        try (Cursor c = getReadableDatabase().rawQuery(
            "SELECT id,payload,notif_key,signature,endpoint,attempts FROM outbox ORDER BY received_at ASC LIMIT 1", null)) {
            if (!c.moveToFirst()) return null;
            return new Item(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getInt(5));
        }
    }
    synchronized boolean isPending(String notificationKey) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM outbox WHERE notif_key=? LIMIT 1", new String[]{notificationKey})) {
            return c.moveToFirst();
        }
    }
    synchronized int count() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM outbox", null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }
    synchronized void delivered(String id) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues values = new ContentValues();
            values.put("id", id); values.put("sent_at", System.currentTimeMillis());
            db.insertWithOnConflict("sent", null, values, SQLiteDatabase.CONFLICT_REPLACE);
            db.delete("outbox", "id=?", new String[]{id});
            db.delete("sent", "sent_at < ?", new String[]{String.valueOf(System.currentTimeMillis() - SENT_TTL)});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    synchronized void failed(String id) {
        getWritableDatabase().execSQL("UPDATE outbox SET attempts=attempts+1 WHERE id=?", new Object[]{id});
    }
    static final class Item {
        final String id, payload, key, signature, endpoint;
        final int attempts;
        Item(String id, String payload, String key, String signature, String endpoint, int attempts) {
            this.id=id; this.payload=payload; this.key=key; this.signature=signature;
            this.endpoint=endpoint; this.attempts=attempts;
        }
    }
}
