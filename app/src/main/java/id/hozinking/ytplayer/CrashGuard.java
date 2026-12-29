package id.hozinking.ytplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Penjaga crash Player Video: crash dicatat ke berkas, ditampilkan, dan bisa disalin. */
public final class CrashGuard {
    private CrashGuard() {}

    private static boolean installed;

    public static synchronized void install(Context context) {
        if (installed) return;
        installed = true;
        final Context app = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try { writeLog(app, error); } catch (Throwable ignored) {}
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    public static String logText(Throwable error) {
        StringWriter sw = new StringWriter();
        sw.append("Player Video crash\n");
        sw.append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date())).append('\n');
        sw.append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
          .append(" Android ").append(Build.VERSION.RELEASE)
          .append(" (SDK ").append(String.valueOf(Build.VERSION.SDK_INT)).append(")\n\n");
        error.printStackTrace(new PrintWriter(sw));
        return sw.toString();
    }

    public static void writeLog(Context context, Throwable error) throws Exception {
        File file = new File(context.getFilesDir(), "crash.log");
        try (FileWriter writer = new FileWriter(file, false)) {
            writer.write(logText(error));
        }
    }

    /** Bila ada crash tersimpan dari sesi sebelumnya, tampilkan dengan tombol Salin Log. */
    public static void showPendingCrash(Activity activity) {
        try {
            File file = new File(activity.getFilesDir(), "crash.log");
            if (!file.exists() || file.length() == 0) return;
            String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            file.delete();
            showDialog(activity, "Crash Terakhir", text);
        } catch (Throwable ignored) {}
    }

    public static void showDialog(Activity activity, String title, String text) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(12);
        view.setPadding(40, 24, 40, 24);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(view);
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(scroll)
                .setPositiveButton("Salin Log", (d, w) -> copy(activity, text))
                .setNegativeButton("Tutup", null)
                .show();
    }

    public static void copy(Context context, String text) {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("Player Video log", text));
        android.widget.Toast.makeText(context, "Log disalin", android.widget.Toast.LENGTH_SHORT).show();
    }
}
