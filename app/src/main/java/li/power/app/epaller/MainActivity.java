package li.power.app.epaller;

import android.app.PendingIntent;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.tech.NfcA;
import android.os.Bundle;

import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;

import li.power.app.epaller.databinding.ActivityMainBinding;
import li.power.app.epaller.epaper.EPaperController;

import java.io.IOException;

import android.view.Menu;
import android.view.MenuItem;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    
    private ActivityMainBinding binding;
    
    // UI Components
    private TextInputEditText editTextNumber;
    private Button btnGeneratePreview;
    private Button btnSendToEPaper;
    private ImageView imagePreview;
    private LinearProgressIndicator progressBar;
    private TextView textViewStatus;
    private TextView textViewEPaperInfo; // EPaper info display
    
    // NFC Components
    private boolean mWriteMode = false;
    private Tag detectedTag;
    private int currentEPaperType = EPaperController.EPD_2IN9; // Default 2.9 inch EPaper
    private Bitmap bmp_send; // Image to send
    private Bitmap currentBitmap; // Currently generated image
    private NfcAdapter nfcAdapter;
    private EPaperController epaperController; // E-Paper controller
    private volatile boolean isTransmitting = false; // Transmission state flag
    
    // NFC Foreground Dispatch
    private PendingIntent nfcPendingIntent;
    private IntentFilter[] nfcIntentFilters;
    private String[][] nfcTechLists;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setSupportActionBar(binding.toolbar);
        
        // Initialize E-Paper controller first
        initializeEPaperController();
        
        // Initialize UI components
        initializeUIComponents();
        
        // Initialize NFC functionality
        initializeNFCComponents();
        
        // Set up event listeners
        setupEventListeners();
        
        // Generate initial preview
        generateNumberImage();
    }
    
    private void initializeUIComponents() {
        editTextNumber = findViewById(R.id.editTextNumber);
        btnGeneratePreview = findViewById(R.id.btnGeneratePreview);
        btnSendToEPaper = findViewById(R.id.btnSendToEPaper);
        imagePreview = findViewById(R.id.imagePreview);
        progressBar = findViewById(R.id.progressBar);
        textViewStatus = findViewById(R.id.textViewStatus);
        textViewEPaperInfo = findViewById(R.id.textViewEPaperInfo);
        
        // Display EPaper specification info
        updateEPaperInfo();
    }
    
    private void initializeEPaperController() {
        epaperController = new EPaperController(this);
        
        // Set up progress listener
        epaperController.setProgressListener(new EPaperController.EPaperProgressListener() {
            @Override
            public void onProgressUpdate(int progress) {
                runOnUiThread(() -> {
                    progressBar.setProgress(progress);
                    if (progress < 100) {
                        setStatusBody("Sending... " + progress + "%");
                        progressBar.setVisibility(View.VISIBLE);
                        isTransmitting = true; // Mark as transmitting
                    }
                });
            }
            
            @Override
            public void onTransmissionComplete(boolean success) {
                runOnUiThread(() -> {
                    isTransmitting = false; // Mark transmission complete
                    progressBar.setVisibility(View.GONE);
                    if (success) {
                        textViewStatus.setText("✓ Successfully sent to EPaper!");
                        textViewStatus.setTextColor(getColor(android.R.color.holo_green_dark));
                        Toast.makeText(MainActivity.this, "Image sent successfully!", Toast.LENGTH_LONG).show();
                    } else {
                        textViewStatus.setText("✗ Transmission failed");
                        textViewStatus.setTextColor(getColor(android.R.color.holo_red_dark));
                        Toast.makeText(MainActivity.this, "Transmission failed", Toast.LENGTH_LONG).show();
                    }
                    disableWriteMode();
                });
            }
            
            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    isTransmitting = false; // Mark transmission complete
                    progressBar.setVisibility(View.GONE);
                    textViewStatus.setText("✗ Error: " + error);
                    textViewStatus.setTextColor(getColor(android.R.color.holo_red_dark));
                    Toast.makeText(MainActivity.this, "Error: " + error, Toast.LENGTH_LONG).show();
                    disableWriteMode();
                });
            }
        });
    }
    
    private void initializeNFCComponents() {
        // Initialize NFC adapter
        nfcAdapter = NfcAdapter.getDefaultAdapter(this);
        
        // Check NFC availability
        if (nfcAdapter == null) {
            Toast.makeText(this, "NFC is not supported on this device", Toast.LENGTH_LONG).show();
            btnSendToEPaper.setEnabled(false);
            return;
        }
        
        if (!nfcAdapter.isEnabled()) {
            Toast.makeText(this, "Please enable NFC in settings", Toast.LENGTH_LONG).show();
            btnSendToEPaper.setEnabled(false);
        }
        
        // Set up NFC Foreground Dispatch
        setupNFCForegroundDispatch();
    }
    
    private void setupEventListeners() {
        btnGeneratePreview.setOnClickListener(v -> generateNumberImage());
        
        btnSendToEPaper.setOnClickListener(v -> enableWriteMode());
        
        // Auto-generate preview when text changes
        editTextNumber.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            
            @Override
            public void afterTextChanged(Editable s) {
                generateNumberImage();
            }
        });
    }
    

    
    /**
     * Set up NFC Foreground Dispatch to intercept all NFC intents
     */
    private void setupNFCForegroundDispatch() {
        if (nfcAdapter == null) return;
        
        // Create a PendingIntent that will be used for NFC events
        Intent intent = new Intent(this, getClass());
        intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        nfcPendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_MUTABLE);
        
        // Set up intent filters for NFC discovery
        IntentFilter tagDiscovered = new IntentFilter(NfcAdapter.ACTION_TAG_DISCOVERED);
        IntentFilter ndefDiscovered = new IntentFilter(NfcAdapter.ACTION_NDEF_DISCOVERED);
        IntentFilter techDiscovered = new IntentFilter(NfcAdapter.ACTION_TECH_DISCOVERED);
        
        nfcIntentFilters = new IntentFilter[]{tagDiscovered, ndefDiscovered, techDiscovered};
        
        // Set up technology lists
        nfcTechLists = new String[][]{
            new String[]{"android.nfc.tech.NfcA"},
            new String[]{"android.nfc.tech.NfcB"},
            new String[]{"android.nfc.tech.NfcF"},
            new String[]{"android.nfc.tech.NfcV"},
            new String[]{"android.nfc.tech.Ndef"},
            new String[]{"android.nfc.tech.NdefFormatable"}
        };
        
        Log.d(TAG, "NFC Foreground Dispatch configured");
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.menu_main, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();

        if (id == R.id.action_settings) {
            showEPaperTypeDialog();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }
    
    /**
     * Generate bitmap with number in center for EPaper display
     */
    private void generateNumberImage() {
        try {
            String numberText = editTextNumber.getText().toString().trim();
            if (TextUtils.isEmpty(numberText)) {
                numberText = "0";
            }
            
            // Create bitmap with EPaper dimensions
            EPaperController.EPaperSpec spec = epaperController.getEPaperSpec(currentEPaperType);
            int width = spec.width;
            int height = spec.height;
            currentBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(currentBitmap);
            
            // Fill with white background
            canvas.drawColor(Color.WHITE);
            
            // Set up paint for text
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.BLACK);
            paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            
            // Calculate font size to fit nicely
            float fontSize = calculateOptimalFontSize(paint, numberText, width * 0.8f, height * 0.6f);
            paint.setTextSize(fontSize);
            
            // Center the text
            Paint.FontMetrics fontMetrics = paint.getFontMetrics();
            float textWidth = paint.measureText(numberText);
            float textHeight = fontMetrics.bottom - fontMetrics.top;
            
            float x = (width - textWidth) / 2;
            float y = (height - textHeight) / 2 - fontMetrics.top;
            
            // Draw the number
            canvas.drawText(numberText, x, y, paint);
            
            // Draw border (optional)
            Paint borderPaint = new Paint();
            borderPaint.setColor(Color.BLACK);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(2);
            canvas.drawRect(1, 1, width - 1, height - 1, borderPaint);
            
            // Update preview
            runOnUiThread(() -> {
                imagePreview.setImageBitmap(currentBitmap);
                bmp_send = currentBitmap; // Set image to send
                btnSendToEPaper.setEnabled(true);
                textViewStatus.setText("Preview generated - Ready to send");
                textViewStatus.setTextColor(getColor(android.R.color.black));
            });
            
            Log.d(TAG, "Generated image for number: " + numberText + " (font size: " + fontSize + ")");
            
        } catch (Exception e) {
            Log.e(TAG, "Error generating number image", e);
            Toast.makeText(this, "Error generating preview", Toast.LENGTH_SHORT).show();
        }
    }
    
    /**
     * Calculate optimal font size to fit text within given bounds
     */
    private float calculateOptimalFontSize(Paint paint, String text, float maxWidth, float maxHeight) {
        float fontSize = 100f;
        paint.setTextSize(fontSize);
        
        while (fontSize > 12f) {
            Paint.FontMetrics fontMetrics = paint.getFontMetrics();
            float textWidth = paint.measureText(text);
            float textHeight = fontMetrics.bottom - fontMetrics.top;
            
            if (textWidth <= maxWidth && textHeight <= maxHeight) {
                break;
            }
            
            fontSize -= 2f;
            paint.setTextSize(fontSize);
        }
        
        return fontSize;
    }
    
    /**
     * Enable write mode
     */
    private void enableWriteMode() {
        if (bmp_send == null) {
            Toast.makeText(this, "Please generate preview first", Toast.LENGTH_SHORT).show();
            return;
        }
        
        if (nfcAdapter == null || !nfcAdapter.isEnabled()) {
            Toast.makeText(this, "Please enable NFC first", Toast.LENGTH_LONG).show();
            return;
        }
        
        // Enable write mode
        mWriteMode = true;
        
        // Disable button to prevent multiple clicks
        btnSendToEPaper.setEnabled(false);
        
        // Update UI
        textViewStatus.setText("Ready to send - Please tap your EPaper NFC tag");
        textViewStatus.setTextColor(getColor(android.R.color.holo_orange_dark));
        
        // Show user instruction
        Toast.makeText(this, "Ready! Now tap your Waveshare EPaper NFC tag to the back of your phone", Toast.LENGTH_LONG).show();
        
        Log.d(TAG, "Write mode enabled - waiting for NFC tag");
    }
    
    /**
     * Disable write mode
     */
    private void disableWriteMode() {
        mWriteMode = false;
        isTransmitting = false; // Reset transmission state
        btnSendToEPaper.setEnabled(true);
        Log.d(TAG, "Write mode disabled");
    }
    
    /**
     * Update EPaper information display
     */
    private void updateEPaperInfo() {
        EPaperController.EPaperSpec spec = epaperController.getEPaperSpec(currentEPaperType);
        String info = String.format("EPaper: %s (%dx%d)", spec.name, spec.width, spec.height);
        if (spec.supportsThreeColors) {
            info += " [3-Color]";
        }
        textViewEPaperInfo.setText(info);
    }
    

    
    /**
     * Show EPaper type selection dialog
     */
    private void showEPaperTypeDialog() {
        EPaperController.EPaperSpec[] specs = epaperController.getAllSupportedTypes();
        String[] items = new String[specs.length];
        int selectedIndex = currentEPaperType;
        
        for (int i = 0; i < specs.length; i++) {
            items[i] = specs[i].toString();
        }
        
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Select EPaper Model")
               .setSingleChoiceItems(items, selectedIndex, (dialog, which) -> {
                   currentEPaperType = which;
                   updateEPaperInfo();
                   generateNumberImage(); // Regenerate preview
                   dialog.dismiss();
               })
               .setNegativeButton("Cancel", null)
               .show();
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        
        // Enable NFC foreground dispatch
        if (nfcAdapter != null && nfcPendingIntent != null) {
            nfcAdapter.enableForegroundDispatch(this, nfcPendingIntent, nfcIntentFilters, nfcTechLists);
            Log.d(TAG, "NFC Foreground Dispatch enabled - Write mode: " + mWriteMode);
        }

    }
    
    @Override
    protected void onPause() {
        super.onPause();
        
        // Disable NFC foreground dispatch
        if (nfcAdapter != null) {
            nfcAdapter.disableForegroundDispatch(this);
            Log.d(TAG, "NFC Foreground Dispatch disabled - Write mode preserved");
        }
        // Don't disable write mode in onPause, let it persist until explicit completion or error
    }
    
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        
                Log.d(TAG, "NFC Intent received: " + intent.getAction());
        
        if (bmp_send != null && !isTransmitting) {
            detectedTag = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG);
            String[] tech = detectedTag.getTechList();
            
            Log.d(TAG, "Tag technologies: " + java.util.Arrays.toString(tech));
            Log.d(TAG, "Starting transmission to EPaper - WriteMode: " + mWriteMode);
            
            // Send image using EPaperController
            epaperController.sendImage(detectedTag, currentEPaperType, bmp_send);
        } else {
            Log.d(TAG, "Not ready for transmission - WriteMode: " + mWriteMode + 
                  ", HasImage: " + (bmp_send != null) + ", IsTransmitting: " + isTransmitting);
        }
    }
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
        
        // Clean up resources only on actual destroy
        disableWriteMode();
        if (epaperController != null) {
            epaperController.reset();
        }
        Log.d(TAG, "Activity destroyed - cleaned up resources");
    }
    
    /**
     * Update status message on UI thread
     */
    private void setStatusBody(String message) {
        runOnUiThread(() -> {
            textViewStatus.setText(message);
            if (message.contains("Sending...")) {
                progressBar.setVisibility(View.VISIBLE);
            }
        });
    }
}