package com.pocketcommander.mobile;

import android.app.Activity;
import android.content.Context;

/** Wrap every screen before onCreate, preserving non-language configuration and UI mode. */
abstract class LocalizedActivity extends Activity {
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(AppLanguage.wrap(base));}
}
