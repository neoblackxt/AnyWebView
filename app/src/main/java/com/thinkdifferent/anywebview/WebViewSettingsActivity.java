package com.thinkdifferent.anywebview;

import android.app.Activity;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.thinkdifferent.anywebview.injector.WebViewPackages;

import java.text.Collator;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class WebViewSettingsActivity extends Activity {
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final List<PackageInfo> providers = new ArrayList<>();
    private Button reset;
    private TextView selection;
    private boolean saving;
    private ListView list;
    private TextView status;
    private int loadGeneration;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 26) {
            RemoteWebViewSelection.connect(this);
        }
        setContentView(R.layout.webview_settings);
        if (Build.VERSION.SDK_INT >= 28) {
            findViewById(R.id.settings_heading).setAccessibilityHeading(true);
        }
        View root = findViewById(R.id.settings_root);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars()
                                | android.view.WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        root.requestApplyInsets();
        list = findViewById(R.id.providers);
        status = findViewById(R.id.status);
        list.setEmptyView(status);
        reset = findViewById(R.id.reset_selection);
        selection = findViewById(R.id.saved_selection);
        reset.setOnClickListener(view -> saveSelection(null));
        list.setOnItemClickListener((parent, view, position, id) ->
                saveSelection(providers.get(position).packageName));
    }

    private void saveSelection(String packageName) {
        if (saving) {
            showSelection();
            return;
        }
        saving = true;
        reset.setEnabled(false);
        list.setEnabled(false);
        loader.execute(() -> {
            int message;
            try {
                switch (WebViewSelection.set(this, packageName)) {
                    case APPLIED:
                        message = R.string.provider_applied;
                        break;
                    case APPLIED_LOCALLY:
                        message = R.string.provider_applied_locally;
                        break;
                    case CLEARED:
                        message = R.string.selection_cleared;
                        break;
                    case SAVED_FOR_LATER:
                        message = R.string.provider_pending;
                        break;
                    case SAVED_LOCALLY:
                        message = R.string.selection_saved_locally;
                        break;
                    default:
                        message = R.string.selection_save_failed;
                }
            } catch (Exception error) {
                Log.w("anywebview", "Could not update WebView selection", error);
                message = R.string.selection_save_failed;
            }
            int result = message;
            runOnUiThread(() -> {
                if (isDestroyed()) {
                    return;
                }
                saving = false;
                list.setEnabled(true);
                showSelection();
                Toast.makeText(this, result, Toast.LENGTH_LONG).show();
            });
        });
    }

    private void showSelection() {
        String selected = WebViewSelection.get(this);
        reset.setEnabled(!saving && selected != null);
        selection.setText(selected == null ? getString(R.string.no_saved_selection)
                : getString(R.string.saved_selection, selected));
        list.clearChoices();
        for (int i = 0; i < providers.size(); i++) {
            if (providers.get(i).packageName.equals(selected)) {
                list.setItemChecked(i, true);
                break;
            }
        }
        list.requestLayout();
        list.invalidateViews();
    }

    @Override
    protected void onResume() {
        super.onResume();
        showSelection();
        // Refresh after returning from a package install, uninstall, or enable/disable operation.
        int generation = ++loadGeneration;
        loader.execute(() -> {
            try {
                PackageManager pm = getPackageManager();
                int flags = PackageManager.GET_META_DATA | PackageManager.MATCH_DISABLED_COMPONENTS;
                List<PackageInfo> installed = Build.VERSION.SDK_INT >= 33
                        ? pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags))
                        : pm.getInstalledPackages(flags);
                List<PackageInfo> found = new ArrayList<>();
                for (PackageInfo info : installed) {
                    if (WebViewPackages.isProvider(info.applicationInfo)) {
                        found.add(info);
                    }
                }
                Collator collator = Collator.getInstance();
                found.sort((left, right) -> {
                    int byLabel = collator.compare(
                            pm.getApplicationLabel(left.applicationInfo).toString(),
                            pm.getApplicationLabel(right.applicationInfo).toString());
                    return byLabel != 0 ? byLabel : left.packageName.compareTo(right.packageName);
                });
                List<String> rows = new ArrayList<>();
                for (PackageInfo info : found) {
                    String row = getString(R.string.provider_row,
                            pm.getApplicationLabel(info.applicationInfo), info.packageName,
                            info.versionName != null ? info.versionName
                                    : getString(R.string.unknown_version));
                    rows.add(info.applicationInfo.enabled ? row
                            : getString(R.string.disabled_provider_row, row));
                }
                runOnUiThread(() -> {
                    if (isDestroyed() || generation != loadGeneration) return;
                    providers.clear();
                    providers.addAll(found);
                    status.setText(R.string.no_packages);
                    list.setAdapter(new ArrayAdapter<>(this, R.layout.webview_package_row, rows));
                    showSelection();
                });
            } catch (RuntimeException error) {
                Log.e("anywebview", "Could not enumerate WebView packages", error);
                runOnUiThread(() -> {
                    if (isDestroyed() || generation != loadGeneration) return;
                    providers.clear();
                    list.setAdapter(null);
                    status.setText(R.string.package_load_error);
                });
            }
        });
    }

    @Override
    protected void onDestroy() {
        ++loadGeneration;
        loader.shutdown();
        super.onDestroy();
    }
}
