package com.thinkdifferent.anywebview;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Process;

/** Exposes the saved choice to the system server without giving other apps access. */
public final class WebViewSelectionProvider extends ContentProvider {
    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
                        String sortOrder) {
        if (Binder.getCallingUid() != Process.SYSTEM_UID) {
            throw new SecurityException("Only the Android system may read the saved choice");
        }
        long identity = Binder.clearCallingIdentity();
        try {
            MatrixCursor result = new MatrixCursor(new String[]{"selected_package"}, 1);
            result.addRow(new String[]{WebViewSelection.get(getContext())});
            return result;
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
