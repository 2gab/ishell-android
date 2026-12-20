// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app.testfolder;

import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsProvider;
import java.io.File;
import java.io.FileNotFoundException;
import java.util.ArrayList;

/**
 * A documents provider over a folder of the test APK. A document's id is
 * {@code raiz:} and its path. In Java because it runs in the test APK's own
 * process, which has no Kotlin library.
 */
public class TestFolderProvider extends DocumentsProvider {
    static final String AUTHORITY = "com.ishell.app.testfolder.documents";
    static final String ROOT = "raiz:";

    private static final String[] COLUMNS = {
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED,
    };

    static File folder(android.content.Context context) {
        return new File(context.getFilesDir(), "raiz");
    }

    private File file(String id) throws FileNotFoundException {
        File file = new File(folder(getContext()), id.substring(ROOT.length()));
        if (!file.exists()) throw new FileNotFoundException(id);
        return file;
    }

    private void add(MatrixCursor rows, String id, File file) {
        String mime = file.isDirectory() ? Document.MIME_TYPE_DIR : file.getName().endsWith(".lrc") ? "application/octet-stream" : "audio/mpeg";
        rows.addRow(new Object[] {id, file.getName(), mime, file.length(), file.lastModified()});
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor queryRoots(String[] projection) {
        return new MatrixCursor(COLUMNS);
    }

    /** Only the asked columns, in that order: that is what a caller reads by position. */
    private static Cursor project(MatrixCursor all, String[] projection) {
        if (projection == null) return all;
        MatrixCursor rows = new MatrixCursor(projection);
        while (all.moveToNext()) {
            MatrixCursor.RowBuilder row = rows.newRow();
            for (String column : projection) row.add(all.getString(all.getColumnIndexOrThrow(column)));
        }
        return rows;
    }

    @Override
    public Cursor queryDocument(String id, String[] projection) throws FileNotFoundException {
        MatrixCursor rows = new MatrixCursor(COLUMNS);
        add(rows, id, file(id));
        return project(rows, projection);
    }

    @Override
    public Cursor queryChildDocuments(String parent, String[] projection, String order) throws FileNotFoundException {
        MatrixCursor rows = new MatrixCursor(COLUMNS);
        for (File child : file(parent).listFiles()) add(rows, parent.endsWith(":") ? parent + child.getName() : parent + "/" + child.getName(), child);
        return project(rows, projection);
    }

    @Override
    public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal signal) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(id), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public boolean isChildDocument(String parent, String id) {
        return id.startsWith(parent);
    }

    @Override
    public DocumentsContract.Path findDocumentPath(String parent, String id) {
        ArrayList<String> path = new ArrayList<>();
        path.add(ROOT);
        String name = id.substring(ROOT.length());
        for (int slash = name.indexOf('/'); slash >= 0; slash = name.indexOf('/', slash + 1)) path.add(ROOT + name.substring(0, slash));
        if (!name.isEmpty()) path.add(id);
        return new DocumentsContract.Path(null, path);
    }
}
