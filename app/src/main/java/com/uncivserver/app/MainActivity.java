package com.uncivserver.app;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Single-screen control panel for the local Unciv server. */
public class MainActivity extends Activity {

    private static final int REQ_NOTIFICATIONS = 100;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private TextView statusView;
    private TextView urlView;
    private Button toggleButton;
    private Button testButton;
    private Button copyButton;
    private Button shareButton;
    private Button refreshButton;
    private EditText portField;
    private Button savePortButton;
    private TextView fileInfoView;
    private ListView fileList;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ensureNotificationsPermission();
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ UI

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView title = new TextView(this);
        title.setText("Unciv Local Server");
        title.setTextSize(22);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        statusView = new TextView(this);
        statusView.setTextSize(16);
        statusView.setPadding(0, dp(12), 0, dp(12));
        root.addView(statusView);

        urlView = new TextView(this);
        urlView.setTextIsSelectable(true);
        urlView.setTextSize(16);
        urlView.setTypeface(android.graphics.Typeface.MONOSPACE);
        urlView.setPadding(dp(8), dp(8), dp(8), dp(8));
        urlView.setBackgroundColor(0xFFEEEEEE);
        root.addView(urlView);

        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        buttonRow.setPadding(0, dp(8), 0, 0);

        toggleButton = new Button(this);
        toggleButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onToggleClicked();
            }
        });
        buttonRow.addView(toggleButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        testButton = new Button(this);
        testButton.setText("Test connection");
        testButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onTestClicked();
            }
        });
        buttonRow.addView(testButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        copyButton = new Button(this);
        copyButton.setText("Copy");
        copyButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onCopyClicked();
            }
        });
        buttonRow.addView(copyButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        shareButton = new Button(this);
        shareButton.setText("Share");
        shareButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onShareClicked();
            }
        });
        buttonRow.addView(shareButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        root.addView(buttonRow);

        refreshButton = new Button(this);
        refreshButton.setText("Refresh");
        refreshButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refresh();
            }
        });
        root.addView(refreshButton);

        LinearLayout portRow = new LinearLayout(this);
        portRow.setOrientation(LinearLayout.HORIZONTAL);
        portRow.setPadding(0, dp(12), 0, 0);

        TextView portLabel = new TextView(this);
        portLabel.setText("Port:");
        portRow.addView(portLabel);

        portField = new EditText(this);
        portField.setInputType(InputType.TYPE_CLASS_NUMBER);
        portField.setSingleLine(true);
        portRow.addView(portField, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        savePortButton = new Button(this);
        savePortButton.setText("Save");
        savePortButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onSavePortClicked();
            }
        });
        portRow.addView(savePortButton);
        root.addView(portRow);

        TextView help = new TextView(this);
        help.setText(getString(R.string.help_text));
        help.setTextSize(13);
        help.setPadding(0, dp(16), 0, 0);
        root.addView(help);

        fileInfoView = new TextView(this);
        fileInfoView.setTextSize(13);
        fileInfoView.setPadding(0, dp(16), 0, 0);
        root.addView(fileInfoView);

        fileList = new ListView(this);
        root.addView(fileList, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(200)));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    // ------------------------------------------------------------ Actions

    private void onToggleClicked() {
        boolean running = UncivServerService.isServerRunning();
        if (running) {
            stopService(new Intent(this, UncivServerService.class));
            toast("Server stopped");
        } else {
            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(new Intent(this, UncivServerService.class));
            } else {
                startService(new Intent(this, UncivServerService.class));
            }
            toast("Starting server...");
        }
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                refresh();
            }
        }, 700);
    }

    private void onTestClicked() {
        final int port = UncivServerService.getPort();
        testButton.setEnabled(false);
        executor.execute(new Runnable() {
            @Override
            public void run() {
                final String result = testLocalServer(port);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        testButton.setEnabled(true);
                        toast(result);
                    }
                });
            }
        });
    }

    private void onCopyClicked() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        String urls = joinUrls(UncivServerService.getPort());
        if (cm != null && !urls.isEmpty()) {
            cm.setPrimaryClip(ClipData.newPlainText("Unciv server URL", urls));
            toast("Copied");
        } else {
            toast("No address available");
        }
    }

    private void onShareClicked() {
        String urls = joinUrls(UncivServerService.getPort());
        if (urls.isEmpty()) {
            toast("No address available");
            return;
        }
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_TEXT, "Join my Unciv game! Set your multiplayer server to:\n"
                + urls + "\n(Options -> Multiplayer -> Server address)");
        startActivity(Intent.createChooser(share, "Share server address"));
    }

    private void onSavePortClicked() {
        int newPort;
        try {
            newPort = Integer.parseInt(portField.getText().toString().trim());
        } catch (NumberFormatException e) {
            toast("Invalid port");
            return;
        }
        if (newPort < 1 || newPort > 65535) {
            toast("Port must be between 1 and 65535");
            return;
        }
        SharedPreferences prefs = getSharedPreferences(UncivServerService.PREFS_NAME, MODE_PRIVATE);
        prefs.edit().putInt(UncivServerService.KEY_PORT, newPort).apply();

        if (UncivServerService.isServerRunning()) {
            stopService(new Intent(this, UncivServerService.class));
            startService(new Intent(this, UncivServerService.class));
        }
        toast("Port saved");
        refresh();
    }

    // ------------------------------------------------------------ Refresh

    private void refresh() {
        boolean running = UncivServerService.isServerRunning();
        int port = UncivServerService.getPort();

        statusView.setText(running
                ? "Status: RUNNING on port " + port
                : "Status: STOPPED (port " + port + ")");
        toggleButton.setText(running ? "Stop server" : "Start server");

        List<String> urls = NetworkUtils.getServerUrls(port);
        if (urls.isEmpty()) {
            urlView.setText("No network address found.\n"
                    + "Turn on the Wi-Fi hotspot on this phone and press Refresh.");
        } else {
            urlView.setText(joinUrls(port));
        }

        portField.setText(String.valueOf(port));

        File dir = UncivServerService.getStorageDir();
        if (dir == null) {
            dir = new File(getFilesDir(), "MultiplayerFiles");
        }
        File[] files = dir.listFiles();
        List<File> saves = new ArrayList<File>();
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && !f.getName().endsWith(".tmp")) saves.add(f);
            }
        }
        Collections.sort(saves, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getName().compareTo(b.getName());
            }
        });

        fileInfoView.setText("Saved games on this server (" + saves.size() + "):");
        List<String> lines = new ArrayList<String>();
        for (File f : saves) {
            lines.add(f.getName() + "  (" + humanSize(f.length()) + ")");
        }
        final List<File> finalSaves = saves;
        fileList.setAdapter(new ArrayAdapter<String>(this,
                android.R.layout.simple_list_item_1, lines));
        fileList.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
                deleteFilePrompt(finalSaves.get(position));
                return true;
            }
        });
    }

    private void deleteFilePrompt(final File file) {
        new android.app.AlertDialog.Builder(this)
                .setTitle("Delete save")
                .setMessage("Delete " + file.getName() + " from the server?")
                .setPositiveButton("Delete", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        //noinspection ResultOfMethodCallIgnored
                        file.delete();
                        toast("Deleted");
                        refresh();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ------------------------------------------------------------ Helpers

    private String testLocalServer(int port) {
        try {
            URL url = new URL("http://127.0.0.1:" + port + "/isalive");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(3000);
            int code = conn.getResponseCode();
            String body = new String(readAll(conn), "UTF-8");
            conn.disconnect();
            if (code == 200 && body.contains("\"authVersion\":0")) {
                return "Success! Local server answered /isalive correctly.";
            }
            return "Unexpected response: " + code + " " + body;
        } catch (Exception e) {
            return "Failed: " + e.getMessage();
        }
    }

    private static byte[] readAll(HttpURLConnection conn) throws IOException {
        java.io.InputStream in = conn.getInputStream();
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    private String joinUrls(int port) {
        StringBuilder sb = new StringBuilder();
        for (String url : NetworkUtils.getServerUrls(port)) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(url);
        }
        return sb.toString();
    }

    private static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void ensureNotificationsPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
        }
    }
}
