// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.testfolder;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Lets a test, which runs in the app's process, fill {@link TestFolderProvider}'s folder and be granted it. */
public class TestFolderControl extends ContentProvider {

    @Override
    public Bundle call(String method, String argument, Bundle extras) {
        File folder = TestFolderProvider.folder(getContext());
        switch (method) {
            case "write":
                File file = new File(folder, argument);
                file.getParentFile().mkdirs();
                try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write(extras.getByteArray("bytes"));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
                return null;
            case "grant":
                Uri tree = DocumentsContract.buildTreeDocumentUri(TestFolderProvider.AUTHORITY, TestFolderProvider.ROOT);
                getContext().grantUriPermission(argument, tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
                return null;
            case "delete":
                delete(new File(folder, argument));
                return null;
            default:
                throw new IllegalArgumentException(method);
        }
    }

    private static void delete(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) delete(child);
        file.delete();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] arguments, String order) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] arguments) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] arguments) {
        return 0;
    }
}
