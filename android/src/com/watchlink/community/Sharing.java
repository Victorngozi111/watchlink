package com.watchlink.community;

import android.content.*;
import android.database.Cursor;
import android.net.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.json.JSONObject;

final class Sharing {

  static String hash(InputStream stream) throws Exception {
    java.security.MessageDigest md = java.security.MessageDigest.getInstance(
      "SHA-256"
    );
    try (InputStream in = stream) {
      byte[] block = new byte[131072];
      int n;
      while ((n = in.read(block)) != -1) {
        Transfers.checkpoint();
        md.update(block, 0, n);
      }
    }
    StringBuilder hex = new StringBuilder();
    for (byte b : md.digest())
      hex.append(String.format(Locale.ROOT, "%02x", b & 255));
    return hex.toString();
  }

  static String clip(Context c, String action, String text) throws Exception {
    JSONObject pair = new JSONObject(State.prefs(c).getString("pairing", ""));
    JSONObject reply = Peers.post(
      c,
      pair,
      "/native/clip",
      new JSONObject().put("action", action).put("text", text)
    );
    return reply.optString("text", "");
  }

  static String folder(Context c, Uri tree) throws Exception {
    synchronized (Transfers.MUTEX) {
      File temp = File.createTempFile("folder-", ".zip", c.getCacheDir());
      try {
        String id = DocumentsContract.getTreeDocumentId(tree);
        String name = "Folder";
        try (
          Cursor cur = c
            .getContentResolver()
            .query(
              DocumentsContract.buildDocumentUriUsingTree(tree, id),
              new String[] { Document.COLUMN_DISPLAY_NAME },
              null,
              null,
              null
            )
        ) {
          if (cur != null && cur.moveToFirst()) name = cur.getString(0);
        }
        int[] count = { 0 };
        try (
          ZipOutputStream zip = new ZipOutputStream(
            new BufferedOutputStream(new FileOutputStream(temp))
          )
        ) {
          zip.setLevel(1);
          walk(c, tree, id, "", zip, count, 0, temp);
        }
        if (count[0] == 0) throw new IOException("Choose a folder with files");
        if (temp.length() > Transfers.LIMIT) throw new IOException(
          "Choose a smaller folder"
        );
        return Jobs.sendFile(c, temp, name + ".zip", tree.toString());
      } finally {
        temp.delete();
      }
    }
  }

  static void walk(
    Context c,
    Uri tree,
    String id,
    String base,
    ZipOutputStream zip,
    int[] count,
    int depth,
    File temp
  ) throws Exception {
    if (depth > 32) throw new IOException("Too many nested folders");
    Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
    try (
      Cursor cur = c
        .getContentResolver()
        .query(
          children,
          new String[] {
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
          },
          null,
          null,
          null
        )
    ) {
      if (cur == null) throw new IOException("Cannot read folder");
      while (cur.moveToNext()) {
        Transfers.checkpoint();
        String child = cur.getString(0),
          name = cur.getString(1);
        if (name == null || name.startsWith(".")) continue;
        if (
          name.contains("/") || name.contains("\\") || name.contains(":")
        ) throw new IOException("Rename " + name + " first");
        String rel = base + name;
        if (Document.MIME_TYPE_DIR.equals(cur.getString(2))) {
          zip.putNextEntry(new ZipEntry(rel + "/"));
          zip.closeEntry();
          walk(c, tree, child, rel + "/", zip, count, depth + 1, temp);
        } else {
          if (++count[0] > 10000) throw new IOException(
            "Choose a smaller folder"
          );
          zip.putNextEntry(new ZipEntry(rel));
          try (
            InputStream in = c
              .getContentResolver()
              .openInputStream(
                DocumentsContract.buildDocumentUriUsingTree(tree, child)
              )
          ) {
            byte[] block = new byte[65536];
            int n;
            while ((n = in.read(block)) != -1) {
              Transfers.checkpoint();
              zip.write(block, 0, n);
              if (temp.length() > Transfers.LIMIT) throw new IOException(
                "Folder exceeds 2 GiB"
              );
            }
          }
          zip.closeEntry();
        }
      }
    }
  }
}
