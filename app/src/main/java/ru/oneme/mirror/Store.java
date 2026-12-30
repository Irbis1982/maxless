package ru.oneme.mirror;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Local message store on the receiver phone. History is kept indefinitely
 * (no expiry/purge) — rows are removed only when a new pair is created
 * ({@link #clear()} from ReceiverActivity.generatePair).
 */
public final class Store extends SQLiteOpenHelper {

    public static final class Msg {
        public long serverId;
        public String chat, author, text;
        public long ts;
    }

    public static final class ChatSummary {
        public String chat, lastText, lastAuthor;
        public long lastTs;
        public int count;
    }

    public Store(Context ctx) {
        super(ctx, "messages.db", null, 2);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE messages ("
                + "server_id INTEGER PRIMARY KEY, uid TEXT UNIQUE, "
                + "chat TEXT, author TEXT, text TEXT, ts INTEGER)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        db.execSQL("DROP TABLE IF EXISTS messages");
        onCreate(db);
    }

    public void clear() {
        getWritableDatabase().delete("messages", null, null);
    }

    public int count() {
        Cursor c = getReadableDatabase().query("messages",
                new String[]{"COUNT(*)"}, null, null, null, null, null);
        int n = 0;
        if (c.moveToFirst()) n = c.getInt(0);
        c.close();
        return n;
    }

    public void insert(long serverId, String uid, String chat, String author, String text, long ts) {
        ContentValues v = new ContentValues();
        v.put("server_id", serverId);
        v.put("uid", uid);
        v.put("chat", chat);
        v.put("author", author);
        v.put("text", text);
        v.put("ts", ts);
        getWritableDatabase().insertWithOnConflict(
                "messages", null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    public List<ChatSummary> chats() {
        Map<String, ChatSummary> byChat = new LinkedHashMap<>();
        Cursor c = getReadableDatabase().query("messages",
                new String[]{"chat", "author", "text", "ts"}, null, null, null, null,
                "ts DESC, server_id DESC");
        while (c.moveToNext()) {
            String chat = c.getString(0);
            ChatSummary s = byChat.get(chat);
            if (s == null) {
                s = new ChatSummary();
                s.chat = chat;
                s.lastText = c.getString(2);
                s.lastAuthor = c.getString(1);
                s.lastTs = c.getLong(3);
                byChat.put(chat, s);
            }
            s.count++;
        }
        c.close();
        return new ArrayList<>(byChat.values());
    }

    /** All messages across chats, newest first, capped for the history tab. */
    public List<Msg> allMessages(int limit) {
        List<Msg> out = new ArrayList<>();
        Cursor c = getReadableDatabase().query("messages",
                new String[]{"server_id", "chat", "author", "text", "ts"},
                null, null, null, null, "ts DESC, server_id DESC",
                String.valueOf(Math.max(1, limit)));
        while (c.moveToNext()) {
            Msg m = new Msg();
            m.serverId = c.getLong(0);
            m.chat = c.getString(1);
            m.author = c.getString(2);
            m.text = c.getString(3);
            m.ts = c.getLong(4);
            out.add(m);
        }
        c.close();
        return out;
    }

    public List<Msg> messagesFor(String chat) {
        List<Msg> out = new ArrayList<>();
        Cursor c = getReadableDatabase().query("messages",
                new String[]{"server_id", "chat", "author", "text", "ts"},
                "chat=?", new String[]{chat}, null, null, "ts ASC, server_id ASC");
        while (c.moveToNext()) {
            Msg m = new Msg();
            m.serverId = c.getLong(0);
            m.chat = c.getString(1);
            m.author = c.getString(2);
            m.text = c.getString(3);
            m.ts = c.getLong(4);
            out.add(m);
        }
        c.close();
        return out;
    }
}
