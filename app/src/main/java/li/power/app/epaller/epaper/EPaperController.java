package li.power.app.epaller.epaper;

import android.content.Context;
import android.graphics.Bitmap;

import android.nfc.tech.IsoDep;
import android.nfc.Tag;
import android.util.Log;
import waveshare.feng.nfctag.activity.a;

/**
 * EPaper Controller - High-level interface
 * Using official jar implementation
 */
public class EPaperController {
    
    private static final String TAG = "EPaperController";
    
    // EPaper model definitions (based on official definitions)
    public static final int EPD_1IN54B = 0;
    public static final int EPD_1IN54C = 1;
    public static final int EPD_1IN54V2 = 2;
    public static final int EPD_1IN54BCV2 = 3;
    public static final int EPD_2IN13V2 = 4;
    public static final int EPD_2IN13BC = 5;
    public static final int EPD_2IN13D = 6;
    public static final int EPD_2IN9 = 7;
    public static final int EPD_2IN9BC = 8;
    public static final int EPD_2IN9D = 9;
    public static final int EPD_4IN2 = 10;
    public static final int EPD_4IN2BC = 11;
    public static final int EPD_7IN5 = 12;
    public static final int EPD_7IN5BC = 13;
    public static final int EPD_7IN5V2 = 14;
    public static final int EPD_7IN5BCV2 = 15;
    public static final int EPD_2IN7 = 16;
    public static final int EPD_7IN5HD = 17;
    
    // EPaper specification definitions
    private static final int[] EPAPER_WIDTHS = {200, 200, 200, 200, 250, 250, 250, 296, 296, 296, 400, 400, 800, 800, 800, 800, 264, 880};
    private static final int[] EPAPER_HEIGHTS = {200, 200, 200, 200, 122, 122, 122, 128, 128, 128, 300, 300, 480, 480, 480, 480, 176, 528};
    private static final String[] EPAPER_NAMES = {
        "1.54 inch B", "1.54 inch C", "1.54 inch V2", "1.54 inch BC V2",
        "2.13 inch V2", "2.13 inch BC", "2.13 inch D", "2.9 inch", 
        "2.9 inch BC", "2.9 inch D", "4.2 inch", "4.2 inch BC",
        "7.5 inch", "7.5 inch BC", "7.5 inch V2", "7.5 inch BC V2",
        "2.7 inch", "7.5 inch HD"
    };
    
    private final Context context;
    private EPaperProgressListener progressListener;

    private a a;
    
    public interface EPaperProgressListener {
        void onProgressUpdate(int progress);
        void onTransmissionComplete(boolean success);
        void onError(String error);
    }

    
    public EPaperController(Context context) {
        this.context = context;
        this.a = new a();
    }
    
    /**
     * Set progress listener
     */
    public void setProgressListener(EPaperProgressListener listener) {
        this.progressListener = listener;
    }
    
    /**
     * Send image to EPaper using official jar implementation
     */
    public void sendImage(Tag nfcTag, int epaperType, Bitmap bitmap) {
        new Thread(() -> {
            try {
                Log.d(TAG, "Starting image transmission to EPaper type: " + epaperType);
                
                if (progressListener != null) {
                    progressListener.onProgressUpdate(0);
                }
                
                // Get IsoDep instance
                IsoDep isoTag = IsoDep.get(nfcTag);
                if (isoTag == null) {
                    Log.e(TAG, "Failed to get IsoDep instance from tag");
                    if (progressListener != null) {
                        progressListener.onError("Tag does not support IsoDep protocol");
                    }
                    return;
                }
                
                // Create progress tracking thread
                Thread progressThread = createProgressThread();
                progressThread.start();
                isoTag.connect();
                isoTag.setTimeout(1900);
                // Send image using official jar with epaperType parameter
                boolean success = a.r(isoTag, epaperType, bitmap);
                
                // Stop progress tracking
                progressThread.interrupt();
                
                if (progressListener != null) {
                    progressListener.onProgressUpdate(success ? 100 : a.k());
                    progressListener.onTransmissionComplete(success);
                }
                
                Log.d(TAG, "Image transmission completed. Success: " + success);
                
            } catch (Exception e) {
                Log.e(TAG, "Error during image transmission", e);
                if (progressListener != null) {
                    progressListener.onError("Transmission failed: " + e.getMessage());
                }
            }
        }).start();
    }
    
    /**
     * 創建進度跟蹤線程
     */
    private Thread createProgressThread() {
        return new Thread(() -> {
            try {
                while (!Thread.currentThread().isInterrupted()) {
                    int currentProgress = a.k();
                    
                    if (progressListener != null) {
                        progressListener.onProgressUpdate(currentProgress);
                    }
                    
                    if (currentProgress >= 100) {
                        break;
                    }
                    
                    Thread.sleep(100); // Update progress every 100ms
                }
            } catch (InterruptedException e) {
                // Thread interrupted, normal exit
            }
        });
    }
    
    /**
     * Get EPaper specification information
     */
    public EPaperSpec getEPaperSpec(int type) {
        if (type < 0 || type >= EPAPER_WIDTHS.length) {
            return new EPaperSpec(296, 128, "Unknown", false);
        }
        
        boolean supportsThreeColors = isThreeColorEPaper(type);
        
        return new EPaperSpec(
            EPAPER_WIDTHS[type], 
            EPAPER_HEIGHTS[type],
            EPAPER_NAMES[type],
            supportsThreeColors
        );
    }
    
    /**
     * Get all supported EPaper types
     */
    public EPaperSpec[] getAllSupportedTypes() {
        EPaperSpec[] specs = new EPaperSpec[EPAPER_WIDTHS.length];
        for (int i = 0; i < EPAPER_WIDTHS.length; i++) {
            specs[i] = getEPaperSpec(i);
        }
        return specs;
    }
    
    /**
     * Check if image is compatible with specified EPaper size
     */
    public boolean isImageSizeCompatible(Bitmap bitmap, int epaperType) {
        if (bitmap == null) return false;
        
        // Allow any size image since we automatically scale
        return true;
    }
    

    
    /**
     * Reset state
     */
    public void reset() {
        // Official jar will handle state reset
    }
    
    /**
     * Check if it's a three-color EPaper
     */
    private boolean isThreeColorEPaper(int type) {
        return type == EPD_1IN54B || type == EPD_1IN54C || type == EPD_1IN54BCV2 ||
               type == EPD_2IN13BC || type == EPD_2IN9BC || type == EPD_4IN2BC ||
               type == EPD_7IN5BC || type == EPD_7IN5BCV2;
    }
    
    /**
     * EPaper specification class
     */
    public static class EPaperSpec {
        public final int width;
        public final int height;
        public final String name;
        public final boolean supportsThreeColors;
        
        public EPaperSpec(int width, int height, String name, boolean supportsThreeColors) {
            this.width = width;
            this.height = height;
            this.name = name;
            this.supportsThreeColors = supportsThreeColors;
        }
        
        @Override
        public String toString() {
            return String.format("%s (%dx%d)%s", name, width, height, 
                    supportsThreeColors ? " [3-Color]" : "");
        }
    }
}