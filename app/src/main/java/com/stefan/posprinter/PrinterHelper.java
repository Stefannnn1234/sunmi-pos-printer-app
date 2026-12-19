package com.stefan.posprinter;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;

import woyou.aidlservice.jiuiv5.ICallback;
import woyou.aidlservice.jiuiv5.IWoyouService;

/**
 * Wraps the Sunmi built-in printer service (woyou.aidlservice.jiuiv5).
 * Binding code matches Sunmi's own official demo exactly, so it connects
 * the same way their reference app does.
 *
 * Sunmi's printBitmap() hard-caps bitmap width at 384px (58mm thermal head).
 * Rather than let it crop/reject a wider image, every bitmap passed in here
 * is first scaled DOWN to width 384, preserving the full aspect ratio, so
 * the whole photo survives (receipt printers have no fixed page height —
 * only width is limited).
 */
public class PrinterHelper {

    private static final String TAG = "PrinterHelper";
    public static final int MAX_PRINT_WIDTH = 384;

    private static PrinterHelper instance;
    private IWoyouService woyouService;
    private Context appContext;
    private ConnectionListener listener;

    public interface ConnectionListener {
        void onConnected();
        void onDisconnected();
    }

    private final ServiceConnection connService = new ServiceConnection() {
        @Override
        public void onServiceDisconnected(ComponentName name) {
            woyouService = null;
            if (listener != null) listener.onDisconnected();
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            woyouService = IWoyouService.Stub.asInterface(service);
            if (listener != null) listener.onConnected();
        }
    };

    private PrinterHelper() {}

    public static synchronized PrinterHelper getInstance() {
        if (instance == null) instance = new PrinterHelper();
        return instance;
    }

    public boolean isConnected() {
        return woyouService != null;
    }

    public void connect(Context context, ConnectionListener listener) {
        this.appContext = context.getApplicationContext();
        this.listener = listener;
        Intent intent = new Intent();
        intent.setPackage("woyou.aidlservice.jiuiv5");
        intent.setAction("woyou.aidlservice.jiuiv5.IWoyouService");
        try {
            appContext.startService(intent);
        } catch (Exception e) {
            Log.w(TAG, "startService failed (older ROMs sometimes refuse this, binding still works): " + e);
        }
        appContext.bindService(intent, connService, Context.BIND_AUTO_CREATE);
    }

    public void disconnect() {
        if (appContext != null) {
            try {
                appContext.unbindService(connService);
            } catch (Exception ignored) {}
        }
        woyouService = null;
    }

    /** Scales a bitmap so its width is exactly MAX_PRINT_WIDTH, keeping full aspect ratio (no cropping). */
    public static Bitmap scaleForPrinting(Bitmap source) {
        int w = source.getWidth();
        int h = source.getHeight();
        if (w <= MAX_PRINT_WIDTH) return source;
        float ratio = (float) MAX_PRINT_WIDTH / (float) w;
        int newH = Math.round(h * ratio);
        return Bitmap.createScaledBitmap(source, MAX_PRINT_WIDTH, newH, true);
    }

    public void printPhoto(Bitmap bitmap, ICallback callback) throws RemoteException {
        if (woyouService == null) throw new RemoteException("Printer service not connected");
        Bitmap toPrint = scaleForPrinting(bitmap);
        woyouService.setAlignment(1, callback);
        woyouService.printBitmap(toPrint, callback);
        woyouService.lineWrap(4, callback);
    }

    /**
     * Prints a simple label: a bold-ish title line, an optional subtitle/price line,
     * and an optional CODE128 barcode under it, then feeds paper for tearing.
     */
    public void printLabel(String title, String subtitle, String barcodeData, ICallback callback) throws RemoteException {
        if (woyouService == null) throw new RemoteException("Printer service not connected");
        woyouService.setAlignment(1, callback);
        if (title != null && !title.trim().isEmpty()) {
            woyouService.printTextWithFont(title.trim() + "\n", "", 36f, callback);
        }
        if (subtitle != null && !subtitle.trim().isEmpty()) {
            woyouService.printTextWithFont(subtitle.trim() + "\n", "", 24f, callback);
        }
        if (barcodeData != null && !barcodeData.trim().isEmpty()) {
            woyouService.lineWrap(1, callback);
            // symbology 8 = CODE128, height 120, width module 2, text printed below barcode
            woyouService.printBarCode(barcodeData.trim(), 8, 120, 2, 2, callback);
        }
        woyouService.lineWrap(4, callback);
    }
}
