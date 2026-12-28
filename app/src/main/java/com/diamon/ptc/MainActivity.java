package com.diamon.ptc;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.text.Editable;
import android.text.Layout;
import android.text.Spannable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.LinkMovementMethod;
import android.text.style.ForegroundColorSpan;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.view.MenuItem;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.annotation.NonNull;
import com.google.android.gms.ads.AdListener;
import com.google.android.gms.ads.AdLoader;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;
import com.google.android.gms.ads.nativead.NativeAd;
import com.google.android.gms.ads.nativead.NativeAdOptions;
import com.google.android.gms.ads.nativead.NativeAdView;
import androidx.core.text.HtmlCompat;
import androidx.documentfile.provider.DocumentFile;

import com.diamon.ptc.databinding.ActivityMainBinding;
import com.diamon.ptc.policy.PolicyActivity;
import com.diamon.ptc.ads.RewardedAdManager;
import com.diamon.ptc.pro.ProAccessDialog;
import com.diamon.ptc.pro.ProPassManager;
import com.diamon.ptc.remote.AcpClient;
import com.diamon.ptc.remote.AgentDialogHelper;
import com.diamon.ptc.remote.GitHubClientActivity;
import com.diamon.ptc.remote.RemoteAgentActivity;
import com.diamon.ptc.remote.RemoteAgentController;
import com.diamon.ptc.remote.RemoteAgentRuntime;
import com.diamon.ptc.remote.RemoteGuideDialog;
import com.diamon.ptc.remote.RemoteSyncEngine;
import com.diamon.ptc.remote.SshTransport;
import com.diamon.utilidades.GestorPantalla;
import com.google.android.material.button.MaterialButton;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends AppCompatActivity {
    private static final String TAG = "MainActivity";
    private static final String PREFS_NAME = "CPicPrefs";
    private static final String KEY_EXPORT_URI = "export_uri";
    private static final String KEY_ACTIVE_PROJECT_PREFIX = "active_project_";
    private static final String WORKSPACE_DIR = "workspace";
    private static final long PROJECT_AUTOSAVE_MS = 900L;
    private static final String KEY_SELECTED_LANGUAGE = "selected_language";
    private static final String KEY_SELECTED_PIC = "selected_pic";
    private static final String KEY_OPT_PACKIHX = "pref_opt_packihx";
    private static final String KEY_OPT_MAKEBIN = "pref_opt_makebin";
    private static final String KEY_OPT_AUTO_APPLY = "pref_opt_auto_apply";
    private static final String KEY_HAS_TERMINAL_CACHE = "has_terminal_cache";
    private static final String TERMINAL_CACHE_FILE = "terminal_cache.tmp";

    private static final Pattern C_PATTERN = Pattern.compile("\\b(void|int|char|unsigned|if|else|while|for|return|static|const|struct|switch|case|break|volatile|typedef|enum|union|signed|long|short|float|double|sizeof|do|goto|extern|register|continue|default|auto|inline|restrict|_Bool|_Complex|_Imaginary)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern C_PREPROCESSOR_PATTERN = Pattern.compile("(?m)^\\s*#\\s*(include|define|ifdef|ifndef|if|elif|else|endif|pragma|error|warning|undef)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern C_COMMENT_PATTERN = Pattern.compile("(?s)/\\*.*?\\*/|//[^\\n\\r]*");
    private static final Pattern C_STRING_PATTERN = Pattern.compile("\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'");
    private static final Pattern C_NUMBER_PATTERN = Pattern.compile("\\b(0x[0-9a-fA-F]+|0b[01]+|0[0-7]+|\\d+(?:\\.\\d+)?)\\b");
    private static final Pattern C_FUNCTION_PATTERN = Pattern.compile("\\b([a-zA-Z_][a-zA-Z0-9_]*)\\s*(?=\\()", Pattern.MULTILINE);

    private static final Pattern ASM_PATTERN = Pattern.compile("\\b(PROCESSOR|INCLUDE|ORG|END|MOVLW|MOVWF|GOTO|CALL|CLRF|BSF|BCF|BANKSEL|EQU|CONFIG|__CONFIG|TRIS[A-E]?|PORT[A-E]?|BTFSC|BTFSS|INCF|DECF|DECFSZ|RLF|RRF|NOP|RETLW|MOVF|ADDWF|SUBWF|ANDWF|IORWF|XORWF|COMF|SWAPF|RLF|RRF|BC|BZ|BNZ|BRA|RETURN|RETFIE|CLRW|CLRWDT|SLEEP|ADDLW|SUBLW|ANDLW|IORLW|XORLW|RETLW|DT|DB|DW|RES|SETC|CLRC|SKPNC|SKPC|SKPNZ|SKPZ)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern ASM_COMMENT_PATTERN = Pattern.compile(";.*$", Pattern.MULTILINE);
    private static final Pattern ASM_LABEL_PATTERN = Pattern.compile("(?m)^\\s*([a-zA-Z_][a-zA-Z0-9_]*)\\s*:");
    private static final Pattern ASM_NUMBER_PATTERN = Pattern.compile("\\b(0x[0-9a-fA-F]+|0b[01]+|[0-9]+[Hh]|[0-9]+)\\b");
    private static final Pattern ASM_DIRECTIVE_PATTERN = Pattern.compile("(?m)^\\s*(#[a-zA-Z_][a-zA-Z0-9_]*|__[a-zA-Z_][a-zA-Z0-9_]*|\\.[a-zA-Z_][a-zA-Z0-9_]*)\\b");
    private static final Pattern ASM_STRING_PATTERN = Pattern.compile("\"(?:\\\\.|[^\"\\\\])*\"");

    /**
     * El resaltado se limita a la ventana visible (más un margen) y a un
     * presupuesto fijo de spans por tipo de token. Antes se coloreaba el
     * documento completo en cada pulsación y MIUI se bloqueaba recorriendo
     * miles de ForegroundColorSpan al calcular la selección (ANR
     * miuix.toolbar.FloatingActionModeHelper.onGetContentRect).
     */
    private static final int HIGHLIGHT_EXTRA_LINES = 24;
    private static final int HIGHLIGHT_CHAR_MARGIN = 1500;
    private static final int MAX_HIGHLIGHT_WINDOW_CHARS = 40000;
    private static final long HIGHLIGHT_DEBOUNCE_MS = 120L;
    private static final int MAX_KEYWORD_SPANS = 100;
    private static final int MAX_PREPROCESSOR_SPANS = 40;
    private static final int MAX_NUMBER_SPANS = 60;
    private static final int MAX_STRING_SPANS = 120;
    private static final int MAX_FUNCTION_SPANS = 80;
    private static final int MAX_COMMENT_SPANS = 200;

    private static class ModuleState {
        final LinkedHashMap<String, String> files = new LinkedHashMap<>();
        String activeFile;
        String currentProjectName; // Nombre efectivo actual (visual y lógico)
    }

    private ActivityMainBinding binding;
    private final AtomicInteger workerCounter = new AtomicInteger(1);
    // Hilos daemon: si el proceso termina, ART no espera a tareas de compilación
    // colgadas antes de destruir la VM (ANR ad004d1e...).
    private final ExecutorService executor = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "c-pic-worker-" + workerCounter.getAndIncrement());
        thread.setDaemon(true);
        return thread;
    });
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private GpUtilsExecutor gpUtils;
    private SdccExecutor sdcc;
    private ActivityResultLauncher<Intent> folderPickerLauncher;
    private ActivityResultLauncher<Intent> sourceFilePickerLauncher;

    private final ModuleState asmState = new ModuleState();
    private final ModuleState cState = new ModuleState();
    private final List<ForegroundColorSpan> activeHighlightSpans = new ArrayList<>();
    private final Runnable highlightTask = this::applySyntaxHighlighting;
    private boolean isApplyingHighlight;
    private boolean isApplyingRemoteProjectSync;
    private boolean isUpdatingProjectName; // Flag para evitar bucles infinitos en el TextWatcher
    private boolean currentModeIsC;
    private InterstitialAd mInterstitialAd;
    private long mInterstitialLoadedAt = 0;
    private long mLastInterstitialShownAt = 0;
    private boolean mInterstitialLoading = false;
    private NativeAd mNativeAd;
    private AdView mBannerAdView;
    private boolean mBannerLoaded = false;
    /**
     * Ancho usado al crear el banner. AdView solo admite setAdSize() una vez;
     * para cambiar de tamaño hay que destruirlo y crear otro.
     */
    private int mBannerWidthDp = -1;
    /** Un intersticial cargado se descarta pasado este tiempo. */
    private static final long INTERSTITIAL_TTL_MS = 60 * 60 * 1000L;
    /** Tiempo mínimo entre dos intersticiales. */
    private static final long INTERSTITIAL_COOLDOWN_MS = 3 * 60 * 1000L;
    private boolean adsRequested = false;
    private BillingManager billingManager;
    private ProPassManager proPassManager;
    private RewardedAdManager rewardedAdManager;
    private Runnable pendingProAction;
    private Boolean lastProActive;
    /** Menú actual, para actualizar el contador sin recrearlo cada segundo. */
    private android.view.Menu optionsMenu;
    private final Runnable proPassTicker = new Runnable() {
        @Override
        public void run() {
            if (binding == null || proPassManager == null) {
                return;
            }
            if (proPassManager.hasActivePass()) {
                updateProMenuItem(optionsMenu);
                mainHandler.postDelayed(this, 1000L);
            } else {
                refreshProUi();
                syncAdsWithProState();
                maybeDisconnectExpiredProPass();
            }
        }
    };

    // Multi-port architecture support
    private static final String KEY_SELECTED_ARCH = "selected_arch";
    private static final String KEY_SELECTED_SUB_ARCH = "selected_sub_arch";
    private PortConfig currentPort = PortRegistry.getPort(0);
    private int currentSubArchIndex = 0;
    private ProjectStore projectStore;
    private ProjectStore.Project activeProject;
    private String activeArchKey = "pic14";
    // PIC separa C y ASM en dos espacios independientes: cada uno tiene su
    // propia plantilla, lista de proyectos y proyecto activo.
    private String activeWorkspaceKey = "pic14";
    private boolean isLoadingProject;
    private final Runnable projectAutosaveTask = this::persistActiveProject;

    private final List<StringBuilder> consoleLines = new ArrayList<>();
    private int currentLineIndex = -1;
    private boolean cursorAtStartOfLine = false;
    private final Handler logHandler = new Handler(Looper.getMainLooper());
    private boolean isLogUpdatePending = false;
    private volatile boolean isCompiling = false;
    private final StringBuilder activeBuildLog = new StringBuilder();
    private volatile boolean capturingBuildLog = false;
    private boolean consentRequested = false;
    private GestorPantalla gestorPantalla;
    /** Última instantánea estable del proyecto, para lecturas fuera del hilo UI. */
    private volatile java.util.Map<String, String> remoteProjectSnapshotCache = Collections.emptyMap();
    private final RemoteAgentRuntime.ProjectBridge remoteProjectBridge = new RemoteAgentRuntime.ProjectBridge() {
        @Override
        public String getActiveProjectName() {
            return activeProjectName();
        }

        @Override
        public String getActiveProjectId() {
            if (activeProject == null) {
                return "";
            }
            // El espejo Git se separa por espacio de trabajo: dos lenguajes o
            // arquitecturas pueden tener un proyecto con el mismo nombre sin
            // compartir repositorio.
            return activeWorkspaceKey + "_" + activeProject.id;
        }

        @Override
        public String getActiveProjectLanguage() {
            if (currentPort == null) {
                return "";
            }
            if (!currentPort.hasAsmMode) {
                return "C";
            }
            return workspaceIsC() ? "C" : "ASM";
        }

        @Override
        public String getActiveProjectArchitecture() {
            if (currentPort == null) {
                return "";
            }
            StringBuilder architecture = new StringBuilder();
            if (currentPort.familyName != null) {
                architecture.append(currentPort.familyName);
            }
            if (currentPort.subArchLabels != null
                    && currentSubArchIndex >= 0
                    && currentSubArchIndex < currentPort.subArchLabels.length) {
                String subArch = currentPort.subArchLabels[currentSubArchIndex];
                if (subArch != null && !subArch.trim().isEmpty()) {
                    if (architecture.length() > 0) {
                        architecture.append(" · ");
                    }
                    architecture.append(subArch.trim());
                }
            }
            return architecture.toString();
        }

        @Override
        public String getActiveProjectMainFile() {
            String activeFile = getCurrentState().activeFile;
            return activeFile == null ? "" : activeFile;
        }

        @Override
        public java.util.Map<String, String> snapshotProjectFiles() {
            // El espejo Git pide la instantánea desde un hilo de trabajo. Los
            // mapas de archivos solo se tocan en el hilo principal, así que se
            // pide una copia allí con un tiempo máximo de espera; si la
            // actividad ya no responde se devuelve la última copia estable.
            if (Looper.myLooper() == Looper.getMainLooper()) {
                // Con una sincronización remota pendiente el editor aún muestra
                // el proyecto anterior: el estado ya actualizado es la fuente.
                if (!pendingRemoteActiveContent) {
                    saveActiveEditorContent();
                }
                java.util.Map<String, String> snapshot = buildProjectSnapshot();
                remoteProjectSnapshotCache = snapshot;
                return snapshot;
            }
            final CountDownLatch latch = new CountDownLatch(1);
            @SuppressWarnings("unchecked")
            final java.util.Map<String, String>[] result = new java.util.Map[1];
            mainHandler.post(() -> {
                try {
                    if (!isFinishing() && !isDestroyed()) {
                        if (!pendingRemoteActiveContent) {
                            saveActiveEditorContent();
                        }
                        result[0] = buildProjectSnapshot();
                        remoteProjectSnapshotCache = result[0];
                    }
                } catch (RuntimeException error) {
                    Log.e(TAG, "No se pudo preparar la instantánea del proyecto", error);
                } finally {
                    latch.countDown();
                }
            });
            try {
                latch.await(3, TimeUnit.SECONDS);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            }
            java.util.Map<String, String> snapshot = result[0];
            if (snapshot != null) {
                return snapshot;
            }
            java.util.Map<String, String> cached = remoteProjectSnapshotCache;
            return cached == null ? Collections.emptyMap() : new LinkedHashMap<>(cached);
        }

        @Override
        public void applyRemoteProjectSync(java.util.Map<String, String> updatedFiles, List<String> deletedFiles) {
            applyRemoteFilesToMainProject(updatedFiles, deletedFiles);
        }
    };

    /** Copia las fuentes visibles del espacio de trabajo activo. Hilo principal. */
    private LinkedHashMap<String, String> buildProjectSnapshot() {
        LinkedHashMap<String, String> all = new LinkedHashMap<>();
        if (workspaceIsC()) {
            all.putAll(cState.files);
        } else {
            all.putAll(asmState.files);
        }
        return all;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        gestorPantalla = new GestorPantalla(this);
        gestorPantalla.habilitarEdgeToEdge();

        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        // El banner se muestra solo cuando AdMob confirma que hay inventario.
        binding.bannerContainer.setVisibility(View.GONE);
        gestorPantalla.aplicarWindowInsetsInferior(binding.getRoot());
        gestorPantalla.ocultarBotonesVirtuales();
        setSupportActionBar(binding.toolbar);

        gpUtils = new GpUtilsExecutor(this);
        sdcc = new SdccExecutor(this);

        initProjectWorkspace();
        RemoteAgentRuntime.get().bindProjectBridge(remoteProjectBridge);

        setupFolderPicker();
        setupSourceFilePicker();
        setupListeners();
        setupLogCopySupport();
        loadActiveProjectForWorkspace();
        initResources();
        setupArchitectureSpinner();

        boolean restored = false;
        if (savedInstanceState != null && savedInstanceState.getBoolean(KEY_HAS_TERMINAL_CACHE, false)) {
            restored = restoreTerminalCache();
        } else {
            deleteTerminalCache();
        }

        if (!restored) {
            log(getString(R.string.log_app_started));
            log(getString(currentModeIsC ? R.string.log_mode_c_active : R.string.log_mode_asm_active));
        }

        // Initialize BillingManager for the lifetime Pro purchase
        billingManager = new BillingManager(this, new BillingManager.BillingListener() {
            @Override
            public void onAdsRemovedChanged(boolean adsRemoved) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (adsRemoved) {
                        onProUnlocked();
                        Toast.makeText(MainActivity.this,
                                getString(R.string.pro_lifetime_active), Toast.LENGTH_LONG).show();
                    }
                    refreshProUi();
                });
            }

            @Override
            public void onPriceLoaded(String formattedPrice) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    refreshProUi();
                });
            }

            @Override
            public void onPurchasesRestored() {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    onProUnlocked();
                    Toast.makeText(MainActivity.this,
                            getString(R.string.iap_purchase_restored), Toast.LENGTH_SHORT).show();
                });
            }
        });
        billingManager.startConnection();

        proPassManager = new ProPassManager(this);
        proPassManager.setListener(this::onProPassStateChanged);
        rewardedAdManager = new RewardedAdManager(this, getString(R.string.ad_rewarded_id));

        refreshProUi();
        syncAdsWithProState();

        // El consentimiento UMP se pide en onResourcesReady(), después de
        // extraer los recursos y ocultar el overlay de carga inicial.
        if (isProLifetime()) {
            hideAdsForPro();
        }
    }

    /**
     * Se ejecuta en el hilo principal cuando los recursos ya están extraídos y
     * el progressbar de inicio se ha ocultado. Solo entonces se solicita el
     * consentimiento UMP, para no mostrar el formulario encima de la carga.
     */
    private void onResourcesReady() {
        if (isFinishing() || isDestroyed() || consentRequested) {
            return;
        }
        consentRequested = true;

        if (isProLifetime()) {
            hideAdsForPro();
            return;
        }

        ConsentManager.requestConsent(this, canRequestAds -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            refreshProUi();
            applyConsentState(canRequestAds);
        });
    }

    /** Inicializa o retira los anuncios según la decisión de privacidad. */
    private void applyConsentState(boolean canRequestAds) {
        if (isProActive() || !canRequestAds) {
            adsRequested = false;
            if (binding != null) {
                if (mBannerAdView != null) {
                    mBannerAdView.pause();
                    mBannerAdView.setVisibility(View.GONE);
                }
                binding.bannerContainer.setVisibility(View.GONE);
            }
            mBannerLoaded = false;
            destroyNativeAd();
            mInterstitialAd = null;
            return;
        }
        if (adsRequested) {
            return;
        }
        adsRequested = true;

        MobileAds.initialize(this, initializationStatus -> postToUi(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            loadBannerAd();
            loadNativeAd();
        }));
    }

    /**
     * Crea el banner adaptable dentro de {@code bannerContainer}.
     *
     * <p>Igual que en PIC K150, Comunicador OTG, EEPROM Flasher y Flash SPI
     * Tool, el {@code AdView} se crea en código con
     * {@link AdSize#getCurrentOrientationAnchoredAdaptiveBannerAdSize} para
     * ocupar todo el ancho útil. Antes el XML fijaba
     * {@code app:adSize="BANNER"} (320x50) y en pantallas de 360-411dp se
     * veían franjas negras a los lados del anuncio.</p>
     */
    private void loadBannerAd() {
        if (binding == null || isFinishing() || isDestroyed()) {
            return;
        }
        if (isProActive() || !ConsentManager.canRequestAds()) {
            binding.bannerContainer.setVisibility(View.GONE);
            return;
        }

        int bannerWidthDp = getAdaptiveBannerWidthDp();
        // setAdSize() solo se puede llamar una vez por AdView. Si cambió el
        // ancho (rotación o pase Pro terminado), se reemplaza la vista.
        if (mBannerAdView != null && mBannerWidthDp != bannerWidthDp) {
            binding.bannerContainer.removeView(mBannerAdView);
            mBannerAdView.destroy();
            mBannerAdView = null;
            mBannerLoaded = false;
        }

        if (mBannerAdView == null) {
            mBannerWidthDp = bannerWidthDp;
            mBannerAdView = new AdView(this);
            mBannerAdView.setAdUnitId(getString(R.string.ad_banner_id));
            mBannerAdView.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(
                    this, bannerWidthDp));
            mBannerAdView.setAdListener(new AdListener() {
                @Override
                public void onAdLoaded() {
                    super.onAdLoaded();
                    if (isProActive()) {
                        // El pase o la compra se activaron mientras cargaba:
                        // no mostrar el banner.
                        mBannerLoaded = false;
                        if (binding != null) {
                            binding.bannerContainer.setVisibility(View.GONE);
                        }
                        if (mBannerAdView != null) {
                            mBannerAdView.setVisibility(View.GONE);
                        }
                        return;
                    }
                    mBannerLoaded = true;
                    if (binding != null && !isFinishing() && !isDestroyed()) {
                        binding.bannerContainer.setVisibility(View.VISIBLE);
                    }
                }

                @Override
                public void onAdFailedToLoad(@NonNull LoadAdError adError) {
                    super.onAdFailedToLoad(adError);
                    mBannerLoaded = false;
                    Log.w(TAG, "Banner ad failed to load: " + adError.getMessage());
                    if (binding != null) {
                        binding.bannerContainer.setVisibility(View.GONE);
                    }
                }
            });
            binding.bannerContainer.removeAllViews();
            binding.bannerContainer.addView(mBannerAdView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        binding.bannerContainer.setVisibility(mBannerLoaded ? View.VISIBLE : View.GONE);
        mBannerAdView.loadAd(new AdRequest.Builder().build());
    }

    /**
     * Calcula el banner adaptable anclado al ancho real de la ventana en la
     * orientación actual, con el mismo criterio que las demás apps.
     */
    private int getAdaptiveBannerWidthDp() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int widthPixels = dm.widthPixels;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            widthPixels = getWindowManager().getCurrentWindowMetrics().getBounds().width();
        }
        return Math.max(1, (int) (widthPixels / dm.density));
    }

    /**
     * Carga el anuncio nativo "NativoC" antes del campo de nombre del
     * proyecto. Se solicita solo con consentimiento y sin compra "Quitar
     * anuncios".
     */
    private void loadNativeAd() {
        if (binding == null || isFinishing() || isDestroyed()) {
            return;
        }
        if (isProActive() || !ConsentManager.canRequestAds()) {
            return;
        }

        if (mNativeAd != null) {
            mNativeAd.destroy();
            mNativeAd = null;
        }

        AdLoader adLoader = new AdLoader.Builder(this, getString(R.string.ad_native_id))
                .forNativeAd(nativeAd -> {
                    if (isFinishing() || isDestroyed()
                            || isProActive()
                            || !ConsentManager.canRequestAds()) {
                        // Los anuncios se desactivaron mientras cargaba (compra
                        // "Quitar anuncios"): descartar y mantener la tarjeta
                        // oculta.
                        nativeAd.destroy();
                        if (binding != null) {
                            binding.nativeAdCard.setVisibility(View.GONE);
                        }
                        return;
                    }
                    if (mNativeAd != null) {
                        mNativeAd.destroy();
                    }
                    mNativeAd = nativeAd;
                    populateNativeAdView(nativeAd, binding.nativeAdView);
                    binding.nativeAdCard.setVisibility(View.VISIBLE);
                })
                .withAdListener(new AdListener() {
                    @Override
                    public void onAdFailedToLoad(@NonNull LoadAdError adError) {
                        Log.w(TAG, "Native ad failed to load: code=" + adError.getCode()
                                + ", message=" + adError.getMessage());
                        if (binding != null) {
                            binding.nativeAdCard.setVisibility(View.GONE);
                        }
                    }
                })
                .withNativeAdOptions(new NativeAdOptions.Builder().build())
                .build();

        adLoader.loadAd(new AdRequest.Builder().build());
    }

    private void populateNativeAdView(NativeAd nativeAd, NativeAdView adView) {
        TextView headlineView = adView.findViewById(R.id.ad_headline);
        TextView bodyView = adView.findViewById(R.id.ad_body);
        TextView ctaView = adView.findViewById(R.id.ad_call_to_action);
        ImageView iconView = adView.findViewById(R.id.ad_app_icon);
        TextView advertiserView = adView.findViewById(R.id.ad_advertiser);

        adView.setHeadlineView(headlineView);
        adView.setBodyView(bodyView);
        adView.setCallToActionView(ctaView);
        adView.setIconView(iconView);
        adView.setAdvertiserView(advertiserView);

        if (headlineView != null) {
            headlineView.setText(nativeAd.getHeadline());
        }

        if (bodyView != null) {
            if (nativeAd.getBody() == null) {
                bodyView.setVisibility(View.GONE);
            } else {
                bodyView.setVisibility(View.VISIBLE);
                bodyView.setText(nativeAd.getBody());
            }
        }

        if (ctaView != null) {
            if (nativeAd.getCallToAction() == null) {
                ctaView.setVisibility(View.INVISIBLE);
            } else {
                ctaView.setVisibility(View.VISIBLE);
                ctaView.setText(nativeAd.getCallToAction());
            }
        }

        if (iconView != null) {
            if (nativeAd.getIcon() == null || nativeAd.getIcon().getDrawable() == null) {
                iconView.setVisibility(View.GONE);
            } else {
                iconView.setImageDrawable(nativeAd.getIcon().getDrawable());
                iconView.setVisibility(View.VISIBLE);
            }
        }

        if (advertiserView != null) {
            if (nativeAd.getAdvertiser() == null) {
                advertiserView.setVisibility(View.GONE);
            } else {
                advertiserView.setText(nativeAd.getAdvertiser());
                advertiserView.setVisibility(View.VISIBLE);
            }
        }

        adView.setNativeAd(nativeAd);
    }

    private void destroyNativeAd() {
        if (mNativeAd != null) {
            mNativeAd.destroy();
            mNativeAd = null;
        }
        if (binding != null) {
            binding.nativeAdCard.setVisibility(View.GONE);
        }
    }

    /** Reaplica el estado tras cambiar las opciones de privacidad. */
    public void onConsentChanged() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        invalidateOptionsMenu();
        applyConsentState(ConsentManager.canRequestAds());
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && gestorPantalla != null) {
            gestorPantalla.ocultarBotonesVirtuales();
        }
    }

    @Override
    protected void onStop() {
        RemoteAgentRuntime.get().removeListener(inlineAgentListener);
        // Al pasar a segundo plano no debe quedar una vista enfocada que pueda
        // quedar desacoplada antes del siguiente focus gain (NPE de ViewRootImpl).
        if (binding != null) {
            clearFocusAndAccessibility(binding.getRoot());
        }
        super.onStop();
    }

    /**
     * Envía trabajo al pool sin propagar {@link RejectedExecutionException} si la
     * actividad ya se está cerrando. Crashlytics 704211d8...: initResources()
     * seguía en un hilo del pool y llamaba a loadDeviceList() después de
     * onDestroy(), cuando el executor ya estaba en shutdown.
     */
    private void executeAsync(@NonNull Runnable task) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        try {
            executor.execute(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                task.run();
            });
        } catch (RejectedExecutionException e) {
            Log.w(TAG, "Tarea descartada: el executor ya está cerrado", e);
        }
    }

    /** Publica en el hilo principal solo si la actividad sigue viva. */
    private void postToUi(@NonNull Runnable action) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        mainHandler.post(() -> {
            if (!isFinishing() && !isDestroyed()) {
                action.run();
            }
        });
    }

    /**
     * Quita el foco de entrada y de accesibilidad antes de desacoplar una vista.
     * Evita el NPE de ViewRootImpl.fireAccessibilityFocusEventIfHasFocusedNode
     * (Crashlytics 3514c195...) cuando se reconstruyen las pestañas.
     */
    private void clearFocusAndAccessibility(@NonNull View view) {
        View focused = view.findFocus();
        if (focused != null) {
            focused.clearFocus();
        }
        clearAccessibilityFocusRecursive(view);
    }

    private void clearAccessibilityFocusRecursive(@NonNull View view) {
        try {
            if (view.isAttachedToWindow() && view.isAccessibilityFocused()) {
                view.performAccessibilityAction(
                        android.view.accessibility.AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS,
                        null);
            }
        } catch (RuntimeException ignored) {
            // La vista pudo desacoplarse entre la comprobación y la acción.
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                clearAccessibilityFocusRecursive(group.getChildAt(i));
            }
        }
    }

    /**
     * Prepara el almacén persistente y recupera la arquitectura guardada.
     * No crea proyectos nuevos: la carga real ocurre después de enlazar la UI.
     */
    private void initProjectWorkspace() {
        projectStore = new ProjectStore(
                new File(getFilesDir(), WORKSPACE_DIR),
                new File(getFilesDir(), "projects"));
        android.content.SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        int savedArch = prefs.getInt(KEY_SELECTED_ARCH, 0);
        currentPort = PortRegistry.getPort(savedArch);
        activeArchKey = architectureKey(currentPort);
        currentSubArchIndex = prefs.getInt(KEY_SELECTED_SUB_ARCH, 0);
        currentModeIsC = savedLanguageIsC(activeArchKey, currentPort);
        activeWorkspaceKey = workspaceKey(activeArchKey, currentPort, currentModeIsC);
        // Los proyectos antiguos eran globales; los de ensamblador se envían
        // al espacio ASM de PIC y el resto al espacio C.
        projectStore.migrateLegacy("pic14_c", "pic14_asm");
    }

    private void loadActiveProjectForWorkspace() {
        if (projectStore == null || currentPort == null) {
            return;
        }
        String savedId = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getString(activeProjectKey(activeWorkspaceKey), null);
        ProjectStore.Project project = savedId == null
                ? null : projectStore.get(activeWorkspaceKey, savedId);
        if (project == null) {
            boolean cWorkspace = workspaceIsC();
            String cCode = cWorkspace
                    ? PortRegistry.getSampleCode(
                            currentPort, currentSubArchIndex, null, true)
                    : "";
            String asmCode = !cWorkspace && currentPort.hasAsmMode
                    ? PortRegistry.getSampleCode(
                            currentPort, currentSubArchIndex, null, false)
                    : "";
            // La plantilla usa el nombre técnico histórico en minúsculas y sin
            // numeración: asm_project para ensamblador y c_project para C.
            String templateName = workspaceIsC() ? "c_project" : "asm_project";
            project = projectStore.getOrCreateTemplate(
                    activeWorkspaceKey,
                    templateName,
                    currentSubArchIndex,
                    cCode,
                    asmCode);
        }
        activateProject(project, false);
    }

    /**
     * Carga un proyecto en los dos estados de edición (C y ASM) y actualiza la
     * pestaña principal. El proyecto anterior se guarda antes de cambiar.
     */
    private void activateProject(ProjectStore.Project project, boolean saveCurrent) {
        if (project == null) {
            return;
        }
        if (saveCurrent && activeProject != null
                && !activeProject.id.equals(project.id)) {
            persistActiveProject();
        }
        isLoadingProject = true;
        try {
            activeProject = project;
            ProjectStore.Snapshot snapshot = projectStore.load(project);
            if (snapshot.isEmpty()) {
                snapshot = buildSeedSnapshot(project);
                projectStore.save(project, snapshot);
            }
            applySnapshot(project, snapshot);
            if (currentPort != null && currentPort.hasSubArchitectures()
                    && snapshot.subArch >= 0
                    && snapshot.subArch < currentPort.subArchLabels.length) {
                currentSubArchIndex = snapshot.subArch;
                if (binding != null && binding.spinnerSubArch != null) {
                    binding.spinnerSubArch.setSelection(currentSubArchIndex);
                }
            }
            currentModeIsC = workspaceIsC();
            if (binding != null) {
                binding.toggleLanguage.check(currentModeIsC
                        ? binding.btnLangC.getId() : binding.btnLangAsm.getId());
            }
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                    .putString(activeProjectKey(activeWorkspaceKey), project.id)
                    .putBoolean(languageKey(activeArchKey), currentModeIsC)
                    .apply();
            renderCurrentModule();
        } finally {
            isLoadingProject = false;
        }
    }

    private void applySnapshot(ProjectStore.Project project, ProjectStore.Snapshot snapshot) {
        cState.files.clear();
        cState.files.putAll(snapshot.cFiles);
        asmState.files.clear();
        asmState.files.putAll(snapshot.asmFiles);

        cState.currentProjectName = project.name;
        asmState.currentProjectName = project.name;
        cState.activeFile = resolveActiveFile(snapshot.activeC, cState.files, true);
        asmState.activeFile = resolveActiveFile(snapshot.activeAsm, asmState.files, false);

        if (workspaceIsC()) {
            ensureStateHasFile(cState, true);
        } else {
            ensureStateHasFile(asmState, false);
        }
    }

    private String resolveActiveFile(String preferred,
                                     LinkedHashMap<String, String> files,
                                     boolean cMode) {
        if (preferred != null && files.containsKey(preferred)) {
            return preferred;
        }
        String wanted = cMode ? ".c" : ".asm";
        for (String name : files.keySet()) {
            if (name.toLowerCase(Locale.US).endsWith(wanted)) {
                return name;
            }
        }
        return files.isEmpty() ? null : files.keySet().iterator().next();
    }

    private void ensureStateHasFile(ModuleState state, boolean cMode) {
        if (!state.files.isEmpty()) {
            if (state.activeFile == null || !state.files.containsKey(state.activeFile)) {
                state.activeFile = state.files.keySet().iterator().next();
            }
            return;
        }
        String base = activeProject == null ? "main" : activeProject.id;
        String name = base + (cMode ? ".c" : ".asm");
        String code = "";
        if (activeProject != null && activeProject.template && currentPort != null) {
            code = PortRegistry.getSampleCode(
                    currentPort, currentSubArchIndex, null, cMode);
        }
        state.files.put(name, code == null ? "" : code);
        state.activeFile = name;
    }

    private ProjectStore.Snapshot buildSeedSnapshot(ProjectStore.Project project) {
        ProjectStore.Snapshot snapshot = new ProjectStore.Snapshot();
        String base = project == null ? "main" : project.id;
        boolean cWorkspace = workspaceIsC();
        if (cWorkspace) {
            String cCode = currentPort == null ? ""
                    : PortRegistry.getSampleCode(
                            currentPort, currentSubArchIndex, getSelectedDevice(), true);
            String cName = base + ".c";
            snapshot.cFiles.put(cName, cCode == null ? "" : cCode);
            snapshot.activeC = cName;
            snapshot.mode = ProjectStore.MODE_C;
        } else {
            String asmCode = currentPort == null ? ""
                    : PortRegistry.getSampleCode(
                            currentPort, currentSubArchIndex, getSelectedDevice(), false);
            String asmName = base + ".asm";
            snapshot.asmFiles.put(asmName, asmCode == null ? "" : asmCode);
            snapshot.activeAsm = asmName;
            snapshot.mode = ProjectStore.MODE_ASM;
        }
        snapshot.subArch = currentSubArchIndex;
        return snapshot;
    }

    private static String architectureKey(PortConfig port) {
        if (port == null) {
            return "pic14";
        }
        String key = ProjectStore.sanitizeId(port.sdccArch);
        return key.isEmpty() ? "pic14" : key;
    }

    /**
     * PIC usa dos espacios de trabajo independientes para que los proyectos de
     * C y de ensamblador no compartan lista, plantilla ni proyecto activo. El
     * resto de arquitecturas mantiene una única clave.
     */
    static String workspaceKey(String archKey, PortConfig port, boolean cMode) {
        if (port != null && port.hasAsmMode) {
            return archKey + (cMode ? "_c" : "_asm");
        }
        return archKey;
    }

    /** Lenguaje del espacio de trabajo activo. */
    private boolean workspaceIsC() {
        if (currentPort == null || !currentPort.hasAsmMode) {
            return true;
        }
        return activeWorkspaceKey != null && activeWorkspaceKey.endsWith("_c");
    }

    private static String languageKey(String archKey) {
        return KEY_SELECTED_LANGUAGE + "_" + archKey;
    }

    /**
     * Recupera el último lenguaje usado en una arquitectura. Las versiones
     * anteriores guardaban una única preferencia global; se usa como respaldo
     * la primera vez que se abre cada arquitectura.
     */
    private boolean savedLanguageIsC(String archKey, PortConfig port) {
        if (port == null || !port.hasAsmMode) {
            return true;
        }
        android.content.SharedPreferences prefs =
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String key = languageKey(archKey);
        if (prefs.contains(key)) {
            return prefs.getBoolean(key, false);
        }
        return prefs.getBoolean(KEY_SELECTED_LANGUAGE, false);
    }

    private static String activeProjectKey(String archKey) {
        return KEY_ACTIVE_PROJECT_PREFIX + archKey;
    }
    
    private void setupLogCopySupport() {
        binding.textLogs.setTextIsSelectable(true);
        binding.textLogs.setLongClickable(true);
        binding.textLogs.setOnLongClickListener(v -> {
            String logs = binding.textLogs.getText() == null ? "" : binding.textLogs.getText().toString();
            if (logs.trim().isEmpty()) {
                Toast.makeText(this, getString(R.string.toast_no_log_text), Toast.LENGTH_SHORT).show();
                return true;
            }

            ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (clipboard == null) {
                Toast.makeText(this, getString(R.string.toast_clipboard_fail), Toast.LENGTH_SHORT).show();
                return true;
            }

            clipboard.setPrimaryClip(ClipData.newPlainText("logs", logs));
            Toast.makeText(this, getString(R.string.toast_logs_copied), Toast.LENGTH_SHORT).show();
            return true;
        });
    }

    private void setupFolderPicker() {
        folderPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null && result.getData().getData() != null) {
                        Uri uri = result.getData().getData();
                        saveExportUri(uri);
                        log(getString(R.string.log_export_folder_updated, uri.toString()));
                        exportToSelectedFolder(uri);
                    }
                });
    }

    private void setupSourceFilePicker() {
        sourceFilePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                        return;
                    }
                    List<Uri> uris = new ArrayList<>();
                    Intent data = result.getData();
                    if (data.getData() != null) {
                        uris.add(data.getData());
                    }
                    if (data.getClipData() != null) {
                        for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                            Uri uri = data.getClipData().getItemAt(i).getUri();
                            if (uri != null) {
                                uris.add(uri);
                            }
                        }
                    }
                    importSourceFiles(uris);
                });
    }

    @Override
    public boolean onCreateOptionsMenu(android.view.Menu menu) {
        optionsMenu = menu;
        getMenuInflater().inflate(R.menu.main_menu, menu);
        updateProMenuItem(menu);
        return true;
    }

    /**
     * El estado Pro se muestra en el menú superior derecho, como en PIC-k150:
     * {@code ⭐ Pro 15 min} mientras corre el pase y {@code 👑 Pro Permanente}
     * con la compra. Sin segundos y sin cambiar el título de la app.
     */
    private void updateProMenuItem(android.view.Menu menu) {
        if (menu == null) {
            return;
        }
        MenuItem proItem = menu.findItem(R.id.action_pro);
        if (proItem == null) {
            return;
        }
        if (isProLifetime()) {
            proItem.setTitle(R.string.menu_pro_lifetime);
        } else if (proPassManager != null && proPassManager.hasActivePass()) {
            CharSequence title = getString(
                    R.string.menu_pro_timer, proPassManager.getRemainingMinutes());
            if (!TextUtils.equals(proItem.getTitle(), title)) {
                proItem.setTitle(title);
            }
        } else {
            proItem.setTitle(R.string.menu_pro);
        }
    }

    @Override
    public boolean onPrepareOptionsMenu(android.view.Menu menu) {
        optionsMenu = menu;
        updateProMenuItem(menu);
        MenuItem privacyItem = menu.findItem(R.id.action_privacy_options);
        if (privacyItem != null) {
            privacyItem.setVisible(ConsentManager.isPrivacyOptionsRequired());
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(android.view.MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_load_sample_code) {
            confirmLoadSampleCode();
            return true;
        } else if (id == R.id.action_clear_editor) {
            confirmClearEditor();
            return true;
        } else if (id == R.id.action_about) {
            showAboutDialog();
            return true;
        } else if (id == R.id.action_import_sources) {
            launchSourceFilePicker();
            return true;
        } else if (id == R.id.action_optional_tools) {
            showOptionalToolsDialog();
            return true;
        } else if (id == R.id.action_remote_agent) {
            RemoteGuideDialog.show(this);
            return true;
        } else if (id == R.id.action_github_client) {
            // Git/GitHub es una función Pro: pase de 15 minutos o compra.
            requestProThen(() -> startActivity(
                    new Intent(MainActivity.this, GitHubClientActivity.class)));
            return true;
        } else if (id == R.id.action_change_export_folder) {
            launchFolderPicker(true);
            return true;
        } else if (id == R.id.action_pro) {
            showProDialog();
            return true;
        } else if (id == R.id.action_policy) {
            startActivity(new Intent(this, PolicyActivity.class));
            return true;
        } else if (id == R.id.action_privacy_options) {
            ConsentManager.showPrivacyOptionsForm(
                    this,
                    error -> {
                        if (error != null) {
                            Toast.makeText(
                                            this,
                                            getString(R.string.privacy_options_error),
                                            Toast.LENGTH_SHORT)
                                    .show();
                        }
                        onConsentChanged();
                    });
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private boolean isTerminalExpanded = false;
    private boolean isTerminalMinimized = false;
    private boolean isAgentChatTabActive = false;
    private boolean inlineAgentBusy = false;
    private boolean windowsIssueDialogShown = false;
    private boolean proExpiryDisconnectPending = false;
    private boolean inlineThoughtExpanded = false;
    private boolean inlineThoughtFinished = false;
    private boolean inlineThoughtUiPending = false;
    private final StringBuilder inlineThoughtBuffer = new StringBuilder();
    private static final int MAX_INLINE_THOUGHT_CHARS = 48 * 1024;
    private static final int MAX_INLINE_THOUGHT_VIEW_CHARS = 12 * 1024;
    private final Runnable inlineThoughtUiTask = () -> {
        inlineThoughtUiPending = false;
        updateInlineThoughtUi();
    };
    /** Evita reconstruir la fila de pestañas dentro de otra pasada de UI. */
    private boolean pendingRemoteTabsRefresh = false;
    private boolean pendingRemoteActiveContent = false;
    private boolean remoteUiRefreshScheduled = false;
    /** {@code true} solo entre onResume y onPause. */
    private boolean activityResumed = false;

    private final RemoteAgentRuntime.Listener inlineAgentListener = new RemoteAgentRuntime.Listener() {
        @Override
        public void onConnectionState(SshTransport.State state, String message) {
            if (state == SshTransport.State.CONNECTING) {
                windowsIssueDialogShown = false;
            }
            if (state == SshTransport.State.DISCONNECTED || state == SshTransport.State.ERROR) {
                inlineAgentBusy = false;
                proExpiryDisconnectPending = false;
            }
            updateInlineAgentStatus(message);
            updateEditorRemoteBadge();
            if (state == SshTransport.State.DISCONNECTED || state == SshTransport.State.ERROR) {
                updateAgentTabLabel();
            }
        }

        @Override
        public void onAgentState(AcpClient.State state, String message) {
            inlineAgentBusy = state == AcpClient.State.BUSY;
            updateInlineAgentStatus(message);
            updateAgentTabLabel();
            if (state != AcpClient.State.BUSY) {
                finishInlineThoughtTurn();
                maybeDisconnectExpiredProPass();
            }
        }

        @Override
        public void onTranscript(RemoteAgentController.TranscriptEvent event) {
            if (binding == null || binding.textInlineTranscript == null || event == null) {
                return;
            }
            if (event.kind == RemoteAgentController.TranscriptKind.THOUGHT) {
                appendInlineThought(event.text);
                return;
            }
            if (event.kind == RemoteAgentController.TranscriptKind.USER) {
                // Cada instrucción abre un turno nuevo: el pensamiento anterior
                // pasa a la transcripción como resumen de una línea y el bloque
                // colapsable queda libre para el turno que empieza.
                summarizeInlineThoughtIntoTurn();
            } else if ((event.kind == RemoteAgentController.TranscriptKind.AGENT
                    || event.kind == RemoteAgentController.TranscriptKind.TOOL)
                    && inlineThoughtBuffer.length() > 0 && !inlineThoughtFinished) {
                finishInlineThoughtTurn();
            }
            AgentDialogHelper.appendTranscriptEvent(
                    binding.textInlineTranscript, binding.scrollInlineTranscript, event);
            if (event.kind == RemoteAgentController.TranscriptKind.SYSTEM
                    && event.text != null
                    && event.text.startsWith("Turno terminado")) {
                finishInlineThoughtTurn();
                maybeDisconnectExpiredProPass();
            }
        }

        @Override
        public void onSyncStatus(String message) {
            updateInlineAgentStatus(message);
            updateEditorRemoteBadge();
        }

        @Override
        public void onConflicts(List<RemoteSyncEngine.Conflict> conflicts) {
            if (!isFinishing() && !isDestroyed()) {
                AgentDialogHelper.showConflictDialogs(MainActivity.this, new ArrayList<>(conflicts), 0);
            }
        }

        @Override
        public void onPermissionRequest(RemoteAgentController.PermissionRequest request) {
            if (!isFinishing() && !isDestroyed()) {
                AgentDialogHelper.showPermissionDialog(MainActivity.this, request);
            }
        }

        @Override
        public void onError(String message, Throwable error) {
            updateInlineAgentStatus(message);
            if (binding != null && binding.textInlineTranscript != null) {
                AgentDialogHelper.appendColoredLine(
                        binding.textInlineTranscript, binding.scrollInlineTranscript,
                        "⚠ " + message, 0xFFF07178);
            }
        }

        @Override
        public void onWindowsHostIssue(String message) {
            updateInlineAgentStatus(message);
            if (binding != null && binding.textInlineTranscript != null) {
                AgentDialogHelper.appendColoredLine(
                        binding.textInlineTranscript, binding.scrollInlineTranscript,
                        "⚠ " + message, 0xFFF07178);
            }
            if (!activityResumed || windowsIssueDialogShown
                    || isFinishing() || isDestroyed()) {
                return;
            }
            windowsIssueDialogShown = true;
            AgentDialogHelper.showWindowsHostIssueDialog(MainActivity.this, message);
        }
    };

    private void setupListeners() {
        if (binding.btnClearLogs != null) {
            binding.btnClearLogs.setOnClickListener(v -> {
                if (isAgentChatTabActive && binding.textInlineTranscript != null) {
                    clearInlineAgentLog();
                } else {
                    clearTerminal();
                }
            });
        }
        if (binding.btnMinimizeTerminal != null) {
            binding.btnMinimizeTerminal.setOnClickListener(v -> toggleTerminalMinimize());
        }
        if (binding.btnToggleTerminalSize != null) {
            binding.btnToggleTerminalSize.setOnClickListener(v -> toggleTerminalSize());
        }
        if (binding.textTerminalTitle != null) {
            binding.textTerminalTitle.setOnClickListener(v -> setAgentChatTabActive(false));
        }
        if (binding.btnTabAgentChat != null) {
            binding.btnTabAgentChat.setOnClickListener(v -> setAgentChatTabActive(true));
        }
        if (binding.headerInlineThought != null) {
            binding.headerInlineThought.setOnClickListener(v -> {
                inlineThoughtExpanded = !inlineThoughtExpanded;
                updateInlineThoughtUi();
            });
        }
        if (binding.btnInlineAgentConfig != null) {
            binding.btnInlineAgentConfig.setOnClickListener(
                    v -> RemoteGuideDialog.show(this));
        }
        if (binding.btnInlineAgentConnect != null) {
            binding.btnInlineAgentConnect.setOnClickListener(v -> handleInlineAgentConnectClick());
        }
        if (binding.btnInlineSend != null) {
            binding.btnInlineSend.setOnClickListener(v -> sendInlineAgentPrompt());
        }
        binding.btnAssemble.setOnClickListener(v -> assembleCode());
        binding.btnViewHex.setOnClickListener(v -> viewGeneratedFile(".hex"));
        binding.btnExport.setOnClickListener(v -> exportFiles());
        if (binding.btnProjectList != null) {
            binding.btnProjectList.setOnClickListener(v -> showProjectManagerDialog());
        }

        // El nombre se aplica al terminar de editar, no en cada pulsación:
        // renombrar el archivo principal con textos intermedios (por ejemplo
        // "P" mientras se escribe "Plantilla") corrompía el proyecto.
        binding.editProjectName.setOnFocusChangeListener((view, hasFocus) -> {
            if (!hasFocus) {
                commitProjectNameEdit();
            }
        });
        binding.editProjectName.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                view.clearFocus();
                return true;
            }
            return false;
        });

        if (binding.textLineNumbers != null && binding.editAsm != null) {
            binding.textLineNumbers.post(() -> {
                binding.textLineNumbers.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, binding.editAsm.getTextSize());
                binding.textLineNumbers.setTypeface(binding.editAsm.getTypeface());
                binding.textLineNumbers.setLineSpacing(binding.editAsm.getLineSpacingExtra(), binding.editAsm.getLineSpacingMultiplier());
                lastLineCount = -1;
                updateLineNumbers();
            });
        }

        binding.editAsm.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                if (isApplyingHighlight || isApplyingRemoteProjectSync) return;
                saveActiveEditorContent();
                updateLineNumbers();
                scheduleSyntaxHighlighting();
                RemoteAgentRuntime.get().onLocalEditorChange(
                        getCurrentState().activeFile,
                        s == null ? "" : s.toString());
                scheduleProjectAutosave();
            }
        });

        // Al desplazarse cambia la zona visible: recolorear solo esa ventana.
        binding.editAsm.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (scrollY != oldScrollY) {
                scheduleSyntaxHighlighting();
            }
        });

        binding.toggleLanguage.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked || isLoadingProject) return;
            boolean targetIsC = checkedId == binding.btnLangC.getId();
            if (targetIsC == currentModeIsC) return;

            if (currentPort != null && currentPort.hasAsmMode) {
                switchPicLanguage(targetIsC);
                return;
            }

            saveActiveEditorContentForMode(currentModeIsC);
            ensureStateHasFile(targetIsC ? cState : asmState, targetIsC);
            currentModeIsC = targetIsC;
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    .edit()
                    .putBoolean(languageKey(activeArchKey), currentModeIsC)
                    .apply();
            renderCurrentModule();
            loadDeviceList();
            scheduleProjectAutosave();
            log(getString(isCurrentCMode() ? R.string.log_mode_c_selected : R.string.log_mode_asm_selected));
        });
    }

    /**
     * Cambia entre los espacios PIC de C y ASM. Cada lenguaje conserva su
     * propia lista y su proyecto activo; el proyecto actual se guarda antes de
     * cargar el del otro espacio.
     */
    private void switchPicLanguage(boolean targetIsC) {
        if (targetIsC == currentModeIsC) {
            return;
        }
        commitProjectNameEdit();
        cancelProjectAutosave();
        persistActiveProject();
        currentModeIsC = targetIsC;
        activeWorkspaceKey = workspaceKey(activeArchKey, currentPort, targetIsC);
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putBoolean(languageKey(activeArchKey), targetIsC)
                .apply();
        activeProject = null;
        loadActiveProjectForWorkspace();
        loadDeviceList();
        log(getString(targetIsC
                ? R.string.log_mode_c_selected : R.string.log_mode_asm_selected));
    }
    
    /**
     * Aplica el nombre escrito en el campo al proyecto activo. Se invoca al
     * perder el foco, al pulsar Done, al cambiar de lenguaje y al pausar la
     * app; así el renombrado nunca usa texto intermedio.
     */
    private void commitProjectNameEdit() {
        if (binding == null || binding.editProjectName == null
                || isUpdatingProjectName || isLoadingProject) {
            return;
        }
        CharSequence text = binding.editProjectName.getText();
        syncProjectNameAndRenameTab(text == null ? "" : text.toString().trim());
    }

    /**
     * Sincroniza el nombre del proyecto con la pestaña principal.
     */
    private void syncProjectNameAndRenameTab(String inputName) {
        if (activeProject == null) {
            return;
        }
        String newName = normalizeProjectName(inputName);
        if (newName.isEmpty()) {
            // Entrada inválida: se restaura el nombre vigente sin renombrar.
            isUpdatingProjectName = true;
            binding.editProjectName.setText(activeProject.name);
            binding.editProjectName.setSelection(binding.editProjectName.getText().length());
            isUpdatingProjectName = false;
            return;
        }
        if (newName.equals(activeProject.name)) {
            return;
        }
        String oldName = activeProject.name;
        activeProject.name = newName;
        cState.currentProjectName = newName;
        asmState.currentProjectName = newName;

        boolean renamed = renameProjectMainFile(cState, oldName, newName, true);
        renamed |= renameProjectMainFile(asmState, oldName, newName, false);
        if (renamed) {
            refreshTabs();
            ModuleState current = getCurrentState();
            if (current.activeFile != null && current.files.containsKey(current.activeFile)) {
                loadActiveFileInEditor();
            }
        }
        scheduleProjectAutosave();
    }

    /**
     * Renombra el archivo principal del proyecto conservando su contenido.
     * El identificador de carpeta no cambia: el nombre visible vive en los
     * metadatos, así que renombrar no mueve ni duplica carpetas.
     */
    private boolean renameProjectMainFile(ModuleState state, String oldName,
                                          String newName, boolean cMode) {
        if (activeProject == null) {
            return false;
        }
        String extension = cMode ? ".c" : ".asm";
        String candidate = oldName + extension;
        if (!state.files.containsKey(candidate)) {
            String stable = activeProject.id + extension;
            if (state.files.containsKey(stable)) {
                candidate = stable;
            } else if (state.activeFile != null
                    && state.activeFile.toLowerCase(Locale.US).endsWith(extension)
                    && state.files.containsKey(state.activeFile)) {
                candidate = state.activeFile;
            } else {
                for (String name : state.files.keySet()) {
                    if (name.toLowerCase(Locale.US).endsWith(extension)) {
                        candidate = name;
                        break;
                    }
                }
            }
        }
        if (!state.files.containsKey(candidate)) {
            return false;
        }
        String target = newName + extension;
        if (candidate.equals(target) || state.files.containsKey(target)) {
            return false;
        }
        String content = state.files.remove(candidate);
        state.files.put(target, content == null ? "" : content);
        if (candidate.equals(state.activeFile)) {
            state.activeFile = target;
        }
        return true;
    }

    private ModuleState getCurrentState() {
        return isCurrentCMode() ? cState : asmState;
    }

    private void renderCurrentModule() {
        isUpdatingProjectName = true; // Evitar disparar el TextWatcher
        ModuleState state = getCurrentState();
        
        if (currentPort != null && currentPort.hasAsmMode && !currentModeIsC) {
            binding.btnAssemble.setText(getString(R.string.btn_assemble));
            binding.editAsm.setHint(currentPort.editorHintAsm != null ? currentPort.editorHintAsm : getString(R.string.hint_editor_asm));
        } else {
            binding.btnAssemble.setText(getString(R.string.btn_compile));
            binding.editAsm.setHint(currentPort != null && currentPort.editorHintC != null ? currentPort.editorHintC : getString(R.string.hint_editor_c));
        }

        // Todos los proyectos, incluido el proyecto base, se pueden renombrar
        // desde este campo. El identificador de carpeta no cambia.
        binding.editProjectName.setEnabled(true);
        binding.editProjectName.setHint(getString(R.string.hint_project_name));
        binding.editProjectName.setText(
                state.currentProjectName == null ? "" : state.currentProjectName);

        refreshTabs();
        loadActiveFileInEditor();
        isUpdatingProjectName = false;
    }

    private void refreshTabs() {
        ModuleState state = getCurrentState();
        clearFocusAndAccessibility(binding.layoutTabs);
        binding.layoutTabs.removeAllViews();
        for (String fileName : state.files.keySet()) {
            android.widget.LinearLayout tabContainer = new android.widget.LinearLayout(this);
            tabContainer.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            tabContainer.setPadding(0, 0, 12, 0);

            MaterialButton tab = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            tab.setText(fileName);
            tab.setTextSize(11f);
            tab.setAllCaps(false);
            tab.setPadding(16, 8, 16, 8);
            if (fileName.equals(state.activeFile)) {
                tab.setStrokeWidth(3);
            }
            tab.setOnClickListener(v -> {
                saveActiveEditorContent();
                state.activeFile = fileName;
                refreshTabs();
                loadActiveFileInEditor();
            });

            MaterialButton closeBtn = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            closeBtn.setText("✕");
            closeBtn.setTextSize(11f);
            closeBtn.setAllCaps(false);
            closeBtn.setMinWidth(0);
            closeBtn.setMinimumWidth(0);
            closeBtn.setPadding(12, 8, 12, 8);
            closeBtn.setOnClickListener(v -> confirmCloseTab(fileName));

            tabContainer.addView(tab);
            tabContainer.addView(closeBtn);
            binding.layoutTabs.addView(tabContainer);
        }

        MaterialButton addTab = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        addTab.setText("+");
        addTab.setTextSize(14f);
        addTab.setAllCaps(false);
        addTab.setMinWidth(0);
        addTab.setMinimumWidth(0);
        addTab.setPadding(18, 8, 18, 8);
        addTab.setOnClickListener(v -> showAddFileDialog());
        binding.layoutTabs.addView(addTab);
    }

    private void confirmCloseTab(String fileName) {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.dialog_close_file_title))
                .setMessage(getString(R.string.dialog_close_file_msg, fileName))
                .setPositiveButton(getString(R.string.btn_close), (d, w) -> closeFileTab(fileName))
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show();
    }

    private void closeFileTab(String fileName) {
        ModuleState state = getCurrentState();
        removeSourceFromProjectIfExists(fileName);
        state.files.remove(fileName);

        if (state.files.isEmpty()) {
            // Si se cierra todo, se crea un nuevo archivo con el nombre ACTUAL del proyecto.
            // Esto respeta si el usuario puso un nombre o si está usando el genérico.
            String ext = isCurrentCMode() ? ".c" : ".asm";
            String defaultName = state.currentProjectName + ext;
            
            state.files.put(defaultName, "");
            state.activeFile = defaultName;
            log(getString(R.string.log_default_tab_created, defaultName));
        } else if (fileName.equals(state.activeFile)) {
            state.activeFile = state.files.keySet().iterator().next();
        }

        refreshTabs();
        loadActiveFileInEditor();
        scheduleProjectAutosave();
    }

    private void removeSourceFromProjectIfExists(String fileName) {
        String projectName = activeProjectName(); // Obtener nombre actual
        if (projectName == null) {
            return;
        }

        File file = new File(activeProjectDir(), fileName);
        if (file.exists()) {
            if (file.delete()) {
                log(getString(R.string.log_file_detached, fileName));
            }
        }
    }

    private void showAddFileDialog() {
        final EditText input = new EditText(this);
        input.setHint(isCurrentCMode() ? getString(R.string.hint_new_file_c) : getString(R.string.hint_new_file_asm));
        input.setTextColor(0xFF121212);
        input.setHintTextColor(0xFF5F6368);
        input.setBackgroundResource(android.R.drawable.editbox_background_normal);
        int horizontalPadding = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 12f, getResources().getDisplayMetrics());
        int verticalPadding = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 10f, getResources().getDisplayMetrics());
        input.setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        input.setSingleLine();
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.dialog_new_file_title))
                .setView(input)
                .setPositiveButton(getString(R.string.btn_add), (d, w) -> {
                    String rawName = input.getText().toString().trim();
                    if (rawName.isEmpty()) {
                        log(getString(R.string.log_invalid_filename));
                        return;
                    }

                    String name = applyDefaultExtensionIfMissing(rawName);
                    
                    if (!isValidExtensionForCurrentMode(name)) {
                        log(getString(isCurrentCMode()
                                ? R.string.log_ext_allowed_c
                                : R.string.log_ext_allowed_asm));
                        return;
                    }

                    ModuleState state = getCurrentState();
                    if (state.files.containsKey(name)) {
                        log(getString(R.string.log_file_already_exists));
                        return;
                    }

                    state.files.put(name, "");
                    state.activeFile = name;
                    refreshTabs();
                    loadActiveFileInEditor();
                    RemoteAgentRuntime.get().onLocalEditorChange(name, "");
                    scheduleProjectAutosave();
                })
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show();
    }

    private String applyDefaultExtensionIfMissing(String fileName) {
        String normalized = fileName.trim();
        int dot = normalized.lastIndexOf('.');
        boolean hasExplicitExtension = dot > 0 && dot < normalized.length() - 1;
        if (hasExplicitExtension) {
            return normalized;
        }

        while (normalized.endsWith(".")) {
            normalized = normalized.substring(0, normalized.length() - 1).trim();
        }

        if (normalized.isEmpty()) {
            return fileName.trim();
        }

        return normalized + (isCurrentCMode() ? ".c" : ".asm");
    }

    private boolean isValidExtensionForCurrentMode(String name) {
        if (isCurrentCMode()) {
            return isCSourceFile(name);
        }
        return isAsmSourceFile(name);
    }

    private boolean isCSourceFile(String name) {
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".c") || lower.endsWith(".h");
    }

    private boolean isAsmSourceFile(String name) {
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".asm") || lower.endsWith(".inc");
    }

    private void launchSourceFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        sourceFilePickerLauncher.launch(intent);
    }

    private void importSourceFiles(List<Uri> uris) {
        if (uris == null || uris.isEmpty()) {
            log(getString(R.string.log_no_files_selected_import));
            return;
        }

        int importedToC = 0;
        int importedToAsm = 0;
        String lastImportedInCurrent = null;
        boolean importedInCurrentModule = false;
        boolean importedInOtherModule = false;
        ModuleState currentState = getCurrentState();

        for (Uri uri : uris) {
            String name = resolveDisplayName(uri);
            if (name == null || name.trim().isEmpty()) {
                log(getString(R.string.log_cant_identify_filename, uri.toString()));
                continue;
            }

            boolean isCFile = isCSourceFile(name);
            boolean isAsmFile = isAsmSourceFile(name);
            if (!isCFile && !isAsmFile) {
                log(getString(R.string.log_file_skipped_ext, name));
                continue;
            }
            // En PIC cada lenguaje tiene su propio proyecto: no se importan
            // fuentes del otro lenguaje dentro del espacio activo.
            if (currentPort != null && currentPort.hasAsmMode) {
                boolean matchesWorkspace = workspaceIsC() ? isCFile : isAsmFile;
                if (!matchesWorkspace) {
                    log(getString(R.string.log_file_skipped_ext, name));
                    continue;
                }
            }

            ModuleState targetState = isCFile ? cState : asmState;
            String content = readTextFromUri(uri);
            String uniqueName = makeUniqueFileName(targetState, name);
            targetState.files.put(uniqueName, content);
            targetState.activeFile = uniqueName;
            if (targetState == currentState) {
                RemoteAgentRuntime.get().onLocalEditorChange(uniqueName, content);
            }

            if (targetState == currentState) {
                lastImportedInCurrent = uniqueName;
                importedInCurrentModule = true;
            } else {
                importedInOtherModule = true;
            }

            if (isCFile) {
                importedToC++;
                log(getString(R.string.log_file_imported_c, uniqueName));
            } else {
                importedToAsm++;
                log(getString(R.string.log_file_imported_asm, uniqueName));
            }
        }

        int totalImported = importedToC + importedToAsm;
        if (totalImported > 0) {
            if (!importedInCurrentModule && importedInOtherModule) {
                if (importedToC > 0 && importedToAsm == 0 && !isCurrentCMode()) {
                    currentModeIsC = true;
                    binding.toggleLanguage.check(binding.btnLangC.getId());
                } else if (importedToAsm > 0 && importedToC == 0 && isCurrentCMode()) {
                    currentModeIsC = false;
                    binding.toggleLanguage.check(binding.btnLangAsm.getId());
                }
            }
            refreshTabs();
            loadActiveFileInEditor();
            scheduleProjectAutosave();
            log(getString(R.string.log_import_success, totalImported));
        } else {
            log(getString(R.string.log_no_valid_files_imported));
        }
    }

    private String resolveDisplayName(Uri uri) {
        String fallback = uri.getLastPathSegment();
        try (android.database.Cursor cursor = getContentResolver().query(uri,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME},
                null,
                null,
                null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String name = cursor.getString(idx);
                    if (name != null && !name.trim().isEmpty()) return name.trim();
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "No se pudo leer nombre del archivo", e);
        }
        return fallback == null ? null : fallback.trim();
    }

    private String readTextFromUri(Uri uri) {
        StringBuilder builder = new StringBuilder();
        try (InputStream in = getContentResolver().openInputStream(uri);
             BufferedReader reader = in == null ? null : new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            if (reader == null) {
                return "";
            }
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line).append('\n');
            }
        } catch (Exception e) {
            Log.e(TAG, "No se pudo leer archivo importado", e);
            log(getString(R.string.log_cant_read_uri, uri.toString()));
        }
        return builder.toString();
    }

    private String makeUniqueFileName(ModuleState state, String originalName) {
        if (!state.files.containsKey(originalName)) {
            return originalName;
        }
        String base = originalName;
        String ext = "";
        int dot = originalName.lastIndexOf('.');
        if (dot > 0) {
            base = originalName.substring(0, dot);
            ext = originalName.substring(dot);
        }
        int i = 1;
        while (state.files.containsKey(base + "_" + i + ext)) {
            i++;
        }
        return base + "_" + i + ext;
    }

    private String getSelectedDevice() {
        if (currentPort != null && currentPort.hasDeviceSelector() && binding.spinnerPic.getSelectedItem() != null) {
            return binding.spinnerPic.getSelectedItem().toString();
        } else if (currentPort != null && currentPort.defaultDevice != null) {
            return currentPort.defaultDevice;
        }
        return null;
    }

    private void confirmLoadSampleCode() {
        String selectedDevice = getSelectedDevice();
        String deviceName = (selectedDevice != null && !selectedDevice.isEmpty())
                ? selectedDevice
                : (currentPort != null ? currentPort.familyName : "");
        String message = getString(R.string.dialog_load_sample_code_message, deviceName);
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.dialog_load_sample_code_title))
                .setMessage(message)
                .setPositiveButton(getString(R.string.btn_load), (d, w) -> loadSampleCodeDirectly(selectedDevice))
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show();
    }

    private void loadSampleCodeDirectly(String selectedDevice) {
        if (currentPort == null) return;
        ModuleState state = getCurrentState();
        if (state.activeFile == null || !state.files.containsKey(state.activeFile)) return;

        String newCode = PortRegistry.getSampleCode(currentPort, currentSubArchIndex, selectedDevice, isCurrentCMode());
        if (newCode != null && !newCode.isEmpty()) {
            state.files.put(state.activeFile, newCode);
            binding.editAsm.setText(newCode);
            binding.editAsm.setSelection(binding.editAsm.getText().length());
            refreshEditorHighlighting();
            updateLineNumbers();
            RemoteAgentRuntime.get().onLocalEditorChange(state.activeFile, newCode);
            scheduleProjectAutosave();
            String deviceName = (selectedDevice != null && !selectedDevice.isEmpty())
                    ? selectedDevice
                    : currentPort.familyName;
            log(getString(R.string.log_sample_code_loaded, deviceName));
        }
    }

    private void confirmClearEditor() {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.dialog_clear_editor_title))
                .setMessage(getString(R.string.dialog_clear_editor_msg))
                .setPositiveButton(getString(R.string.btn_yes), (d, w) -> {
                    binding.editAsm.setText("");
                    saveActiveEditorContent();
                    scheduleProjectAutosave();
                })
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show();
    }

    private void showAboutDialog() {
        String message = getString(R.string.dialog_about_message);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(getString(R.string.dialog_about_title))
                .setMessage(HtmlCompat.fromHtml(message, HtmlCompat.FROM_HTML_MODE_COMPACT))
                .setPositiveButton(getString(R.string.btn_close), null)
                .show();

        TextView textView = dialog.findViewById(android.R.id.message);
        if (textView != null) {
            textView.setMovementMethod(LinkMovementMethod.getInstance());
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    // Proyectos por arquitectura y lenguaje
    // ═══════════════════════════════════════════════════════════════════

    private void showProjectManagerDialog() {
        if (projectStore == null || isFinishing() || isDestroyed()) {
            return;
        }
        commitProjectNameEdit();
        persistActiveProject();
        List<ProjectStore.Project> projects = projectStore.list(activeWorkspaceKey);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(4), dp(4), dp(4), dp(4));

        final AlertDialog[] holder = new AlertDialog[1];
        for (ProjectStore.Project project : projects) {
            list.addView(buildProjectRow(project, holder));
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);

        String family = currentPort == null ? "" : currentPort.familyName;
        if (currentPort != null && currentPort.hasAsmMode) {
            family = family + " · " + (workspaceIsC() ? "C" : "ASM");
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(getString(R.string.project_manager_title, family))
                .setView(scroll)
                .setPositiveButton(R.string.project_new, (d, w) -> showNewProjectDialog())
                .setNegativeButton(R.string.btn_close, null)
                .create();
        holder[0] = dialog;
        dialog.show();
    }

    private View buildProjectRow(ProjectStore.Project project,
                                 AlertDialog[] dialogHolder) {
        boolean isActive = activeProject != null && activeProject.id.equals(project.id);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(10), dp(6), dp(10));
        row.setBackgroundResource(android.R.drawable.list_selector_background);
        row.setOnClickListener(v -> {
            if (dialogHolder[0] != null) {
                dialogHolder[0].dismiss();
            }
            openProjectFromManager(project);
        });

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView name = new TextView(this);
        String displayName = project.name;
        name.setText(isActive
                ? getString(R.string.project_current_name, displayName)
                : displayName);
        name.setTextColor(0xFFFFFFFF);
        name.setTextSize(15f);
        name.setTypeface(name.getTypeface(), android.graphics.Typeface.BOLD);
        info.addView(name);

        List<String> files = ProjectStore.listSourceFiles(project.dir);
        String summary = files.isEmpty()
                ? getString(R.string.project_files_empty)
                : getResources().getQuantityString(R.plurals.project_files_count,
                        files.size(), files.size())
                        + " · " + TextUtils.join(", ", files);
        TextView detail = new TextView(this);
        detail.setText(summary);
        detail.setTextColor(0xFF90A4AE);
        detail.setTextSize(11f);
        detail.setMaxLines(2);
        detail.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(detail);
        row.addView(info);

        MaterialButton delete = new MaterialButton(this);
        delete.setText(R.string.project_delete_action);
        delete.setTextSize(11f);
        delete.setAllCaps(false);
        delete.setMinWidth(0);
        delete.setMinimumWidth(0);
        delete.setPadding(dp(10), dp(4), dp(10), dp(4));
        delete.setTextColor(Color.WHITE);
        delete.setBackgroundTintList(
                ColorStateList.valueOf(getColor(R.color.accent_red)));
        delete.setOnClickListener(v -> {
            if (dialogHolder[0] != null) {
                dialogHolder[0].dismiss();
            }
            confirmDeleteProject(project);
        });
        row.addView(delete);
        return row;
    }

    private void openProjectFromManager(ProjectStore.Project project) {
        if (project == null) {
            return;
        }
        if (activeProject != null && activeProject.id.equals(project.id)) {
            return;
        }
        persistActiveProject();
        activateProject(project, false);
        log(getString(R.string.log_project_opened, project.name));
    }

    private void showNewProjectDialog() {
        if (projectStore == null || isFinishing() || isDestroyed()) {
            return;
        }
        final EditText input = new EditText(this);
        input.setHint(R.string.project_name_hint);
        input.setSingleLine(true);
        input.setTextColor(0xFF121212);
        input.setHintTextColor(0xFF5F6368);
        input.setBackgroundResource(android.R.drawable.editbox_background_normal);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        FrameLayout container = new FrameLayout(this);
        int horizontal = dp(20);
        container.setPadding(horizontal, dp(8), horizontal, 0);
        container.addView(input);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.project_create_title)
                .setView(container)
                .setPositiveButton(R.string.project_create_action, null)
                .setNegativeButton(R.string.btn_cancel, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String name = normalizeProjectName(input.getText().toString());
                    if (name.isEmpty()) {
                        input.setError(getString(R.string.project_name_required));
                        return;
                    }
                    ProjectStore.Project created = createProjectFromTemplate(name);
                    if (created == null) {
                        input.setError(getString(R.string.project_duplicate));
                        return;
                    }
                    dialog.dismiss();
                    openProjectFromManager(created);
                    log(getString(R.string.project_created, created.name));
                }));
        dialog.show();
        input.requestFocus();
    }

    /**
     * Crea un proyecto nuevo con el código de ejemplo de la arquitectura
     * activa. No copia el proyecto que esté abierto ni usa la plantilla
     * mutable del usuario: así el proyecto nace sin archivos ni includes
     * heredados.
     */
    private ProjectStore.Project createProjectFromTemplate(String name) {
        String id = ProjectStore.sanitizeId(name);
        if (id.isEmpty() || ProjectStore.TEMPLATE_ID.equals(id)) {
            return null;
        }
        ProjectStore.Snapshot seed = buildSeedSnapshot(null);
        ProjectStore.Snapshot copy = new ProjectStore.Snapshot();
        boolean cWorkspace = workspaceIsC();
        if (cWorkspace) {
            copy.cFiles.putAll(seed.cFiles);
            copy.activeC = renameSeedMainFile(copy.cFiles, seed.activeC, id, ".c");
            copy.mode = ProjectStore.MODE_C;
        } else {
            copy.asmFiles.putAll(seed.asmFiles);
            copy.activeAsm = renameSeedMainFile(copy.asmFiles, seed.activeAsm, id, ".asm");
            copy.mode = ProjectStore.MODE_ASM;
        }
        copy.subArch = currentSubArchIndex;
        if (copy.cFiles.isEmpty() && copy.asmFiles.isEmpty()) {
            ProjectStore.Snapshot fallback = buildSeedSnapshot(null);
            copy.cFiles.putAll(fallback.cFiles);
            copy.asmFiles.putAll(fallback.asmFiles);
            copy.activeC = renameSeedMainFile(copy.cFiles, fallback.activeC, id, ".c");
            copy.activeAsm = renameSeedMainFile(copy.asmFiles, fallback.activeAsm, id, ".asm");
            copy.mode = fallback.mode;
        }
        return projectStore.create(activeWorkspaceKey, name, copy);
    }

    private String renameSeedMainFile(LinkedHashMap<String, String> files,
                                      String activeName, String projectId,
                                      String extension) {
        if (files.isEmpty()) {
            return "";
        }
        String source = null;
        if (activeName != null && files.containsKey(activeName)
                && activeName.toLowerCase(Locale.US).endsWith(extension)) {
            source = activeName;
        }
        if (source == null) {
            for (String name : files.keySet()) {
                if (name.toLowerCase(Locale.US).endsWith(extension)) {
                    source = name;
                    break;
                }
            }
        }
        if (source == null) {
            source = files.keySet().iterator().next();
        }
        String target = projectId + extension;
        if (source.equals(target) || files.containsKey(target)) {
            return source;
        }
        String content = files.remove(source);
        files.put(target, content == null ? "" : content);
        return target;
    }

    private void confirmDeleteProject(ProjectStore.Project project) {
        String displayName = project.name;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.project_delete_title)
                .setMessage(getString(R.string.project_delete_msg, displayName))
                .setPositiveButton(R.string.project_delete_action, (d, w) -> {
                    boolean wasActive = activeProject != null
                            && activeProject.id.equals(project.id);
                    if (!projectStore.delete(project)) {
                        Toast.makeText(MainActivity.this,
                                R.string.project_delete_failed, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (wasActive) {
                        // Como cualquier proyecto, si se borra el activo se abre
                        // otro de la lista. Solo si no queda ninguno se recurre
                        // al proyecto base de la arquitectura.
                        activeProject = null;
                        List<ProjectStore.Project> remaining =
                                projectStore.list(activeWorkspaceKey);
                        if (!remaining.isEmpty()) {
                            activateProject(remaining.get(0), false);
                        } else {
                            loadActiveProjectForWorkspace();
                        }
                    }
                    log(getString(R.string.project_deleted, displayName));
                    showProjectManagerDialog();
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(getColor(R.color.accent_red)));
        dialog.show();
    }

    private void saveActiveEditorContent() {
        saveActiveEditorContentForMode(currentModeIsC);
    }

    private void saveActiveEditorContentForMode(boolean isCMode) {
        ModuleState state = isCMode ? cState : asmState;
        if (state.activeFile != null) {
            state.files.put(state.activeFile, binding.editAsm.getText().toString());
        }
    }

    private void loadActiveFileInEditor() {
        lastLineCount = -1;
        ModuleState state = getCurrentState();
        String content = state.files.getOrDefault(state.activeFile, "");
        // El enlace anterior apunta a otro archivo: soltarlo antes de reemplazar
        // el texto evita marcar el archivo nuevo como editado localmente.
        RemoteAgentRuntime.get().unbindEditor();
        isApplyingRemoteProjectSync = true;
        try {
            binding.editAsm.setText(content);
            binding.editAsm.setSelection(binding.editAsm.getText().length());
        } finally {
            isApplyingRemoteProjectSync = false;
        }
        refreshEditorHighlighting();
        updateLineNumbers();
        binding.editAsm.post(this::updateLineNumbers);
        RemoteAgentRuntime.get().bindEditor(binding.editAsm, state.activeFile);
        updateEditorRemoteBadge();
    }

    private void applyRemoteFilesToMainProject(java.util.Map<String, String> updatedFiles, List<String> deletedFiles) {
        if (isFinishing() || isDestroyed() || binding == null) {
            return;
        }
        try {
            boolean tabsChanged = false;
            boolean activeContentChanged = false;
            boolean stateChanged = false;
            ModuleState current = getCurrentState();

            if (updatedFiles != null) {
                for (java.util.Map.Entry<String, String> entry : updatedFiles.entrySet()) {
                    String fileName = entry.getKey();
                    if (fileName == null || fileName.trim().isEmpty()) {
                        continue;
                    }
                    String content = entry.getValue() == null ? "" : entry.getValue();
                    ModuleState targetState;
                    if (currentPort != null && currentPort.hasAsmMode) {
                        // El proyecto del espacio activo solo admite su lenguaje.
                        boolean matchesWorkspace = workspaceIsC()
                                ? isCSourceFile(fileName) : isAsmSourceFile(fileName);
                        if (!matchesWorkspace) {
                            continue;
                        }
                        targetState = current;
                    } else {
                        targetState = isCSourceFile(fileName)
                                ? cState
                                : (isAsmSourceFile(fileName) ? asmState : current);
                    }

                    // Si la pestaña única es el archivo principal vacío, se sustituye
                    // por el archivo que llega del agente o de Git.
                    String placeholderName = targetState.currentProjectName
                            + (targetState == cState ? ".c" : ".asm");
                    if (targetState.files.size() == 1
                            && targetState.files.containsKey(placeholderName)
                            && !fileName.equals(placeholderName)) {
                        String placeholderContent = targetState.files.get(placeholderName);
                        if (placeholderContent == null || placeholderContent.trim().isEmpty()) {
                            targetState.files.remove(placeholderName);
                            targetState.activeFile = fileName;
                            if (targetState == current) {
                                tabsChanged = true;
                                activeContentChanged = true;
                            }
                        }
                    }

                    boolean existed = targetState.files.containsKey(fileName);
                    targetState.files.put(fileName, content);
                    if (targetState == current) {
                        stateChanged = true;
                    }
                    if (!existed && targetState == current) {
                        tabsChanged = true;
                    }
                    if (targetState.activeFile == null
                            || !targetState.files.containsKey(targetState.activeFile)) {
                        targetState.activeFile = fileName;
                        if (targetState == current) {
                            tabsChanged = true;
                            activeContentChanged = true;
                        }
                    }
                    if (targetState == current && fileName.equals(current.activeFile)) {
                        activeContentChanged = true;
                    }
                }
            }

            if (deletedFiles != null) {
                for (String fileName : deletedFiles) {
                    if (fileName == null || fileName.isEmpty()) {
                        continue;
                    }
                    if (cState.files.remove(fileName) != null) {
                        if (cState.files.isEmpty()) {
                            String fallback = cState.currentProjectName + ".c";
                            cState.files.put(fallback, "");
                            cState.activeFile = fallback;
                        } else if (fileName.equals(cState.activeFile)) {
                            cState.activeFile = cState.files.keySet().iterator().next();
                        }
                        if (current == cState) {
                            tabsChanged = true;
                            activeContentChanged = true;
                            stateChanged = true;
                        }
                    }
                    if (asmState.files.remove(fileName) != null) {
                        if (asmState.files.isEmpty()) {
                            String fallback = asmState.currentProjectName + ".asm";
                            asmState.files.put(fallback, "");
                            asmState.activeFile = fallback;
                        } else if (fileName.equals(asmState.activeFile)) {
                            asmState.activeFile = asmState.files.keySet().iterator().next();
                        }
                        if (current == asmState) {
                            tabsChanged = true;
                            activeContentChanged = true;
                            stateChanged = true;
                        }
                    }
                }
            }

            if (tabsChanged || activeContentChanged || stateChanged) {
                pendingRemoteTabsRefresh |= tabsChanged;
                pendingRemoteActiveContent |= activeContentChanged;
                scheduleRemoteUiRefresh();
                if (activityResumed) {
                    scheduleProjectAutosave();
                } else {
                    // Con la ventana Git delante, el editor todavía muestra el
                    // texto anterior. Se guarda el estado ya actualizado sin
                    // volver a leer el editor para no pisar el clon.
                    persistActiveProject();
                }
            }
        } catch (RuntimeException error) {
            // Un fallo al reconstruir pestañas o reemplazar el texto no debe
            // cerrar la app: la sincronización se reintenta en el próximo ciclo.
            Log.e(TAG, "No se pudo aplicar la sincronización remota al proyecto", error);
        }
    }

    /**
     * Aplica los cambios de UI de la sincronización después de que termine la
     * pasada actual. Reconstruir las pestañas dentro del mismo callback que
     * modifica el editor puede dejar vistas a medio medir y cerrar la app en
     * algunos dispositivos; separándolo se evita esa reentrada.
     */
    private void scheduleRemoteUiRefresh() {
        // Mientras la ventana de GitHub (u otra actividad) está delante, el
        // editor no debe reconstruirse: se difiere hasta onResume para evitar
        // cuelgues al volver del clonado.
        if (!activityResumed) {
            return;
        }
        if (remoteUiRefreshScheduled) {
            return;
        }
        remoteUiRefreshScheduled = true;
        mainHandler.post(() -> {
            remoteUiRefreshScheduled = false;
            if (!activityResumed) {
                return;
            }
            boolean tabs = pendingRemoteTabsRefresh;
            boolean content = pendingRemoteActiveContent;
            pendingRemoteTabsRefresh = false;
            pendingRemoteActiveContent = false;
            if (isFinishing() || isDestroyed() || binding == null) {
                return;
            }
            if (tabs) {
                refreshTabsSafely();
            }
            if (content) {
                ModuleState current = getCurrentState();
                String activePath = RemoteAgentRuntime.get().findRemotePath(current.activeFile);
                String openPath = RemoteAgentRuntime.get().editor().openPath();
                boolean live = RemoteAgentRuntime.get().editor().isAttached()
                        && activePath != null
                        && activePath.equals(openPath);
                if (live) {
                    updateEditorRemoteBadge();
                } else {
                    loadActiveFileInEditorSafely();
                }
            }
        });
    }

    private void refreshTabsSafely() {
        try {
            refreshTabs();
        } catch (RuntimeException error) {
            Log.e(TAG, "No se pudieron reconstruir las pestañas del editor", error);
        }
    }

    private void loadActiveFileInEditorSafely() {
        try {
            loadActiveFileInEditor();
        } catch (RuntimeException error) {
            Log.e(TAG, "No se pudo cargar el archivo activo en el editor", error);
        }
    }

    private int lastLineCount = -1;

    public static int countLines(CharSequence text) {
        if (text == null || text.length() == 0) return 1;
        int count = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                count++;
            }
        }
        return count;
    }

    private void updateLineNumbers() {
        if (binding.editAsm == null || binding.textLineNumbers == null) return;
        CharSequence text = binding.editAsm.getText();
        int textLines = countLines(text);
        int layoutLines = binding.editAsm.getLineCount();
        int lines = Math.max(textLines, layoutLines);
        if (lines == lastLineCount) {
            return;
        }
        lastLineCount = lines;

        StringBuilder sb = new StringBuilder(lines * 4);
        for (int i = 1; i <= lines; i++) {
            sb.append(i);
            if (i < lines) {
                sb.append('\n');
            }
        }
        binding.textLineNumbers.setText(sb.toString());
    }

    /** Programa un resaltado con debounce para no trabajar en cada pulsación. */
    private void scheduleSyntaxHighlighting() {
        mainHandler.removeCallbacks(highlightTask);
        mainHandler.postDelayed(highlightTask, HIGHLIGHT_DEBOUNCE_MS);
    }

    /** Fuerza un resaltado inmediato y otro tras el layout (cambio de archivo o modo). */
    private void refreshEditorHighlighting() {
        mainHandler.removeCallbacks(highlightTask);
        applySyntaxHighlighting();
        binding.editAsm.post(this::applySyntaxHighlighting);
    }

    private void applySyntaxHighlighting() {
        mainHandler.removeCallbacks(highlightTask);

        Editable editable = binding.editAsm.getText();
        if (editable == null) return;

        isApplyingHighlight = true;
        try {
            // Solo se eliminan los spans propios; nunca se reemplaza el texto,
            // así no se recrean miles de spans ni se disparan TextWatchers.
            for (ForegroundColorSpan span : activeHighlightSpans) {
                editable.removeSpan(span);
            }
            activeHighlightSpans.clear();

            int length = editable.length();
            if (length == 0) return;

            int windowStart = 0;
            int windowEnd = Math.min(length, 20000);
            Layout layout = binding.editAsm.getLayout();
            if (layout != null && layout.getLineCount() > 0) {
                int scrollY = Math.max(0, binding.editAsm.getScrollY());
                int viewHeight = binding.editAsm.getHeight();
                if (viewHeight <= 0) {
                    viewHeight = Math.max(1, binding.editAsm.getLineHeight()) * 30;
                }
                int firstLine = Math.max(0,
                        layout.getLineForVertical(scrollY) - HIGHLIGHT_EXTRA_LINES);
                int lastLine = Math.min(layout.getLineCount() - 1,
                        layout.getLineForVertical(scrollY + viewHeight) + HIGHLIGHT_EXTRA_LINES);
                windowStart = layout.getLineStart(firstLine);
                windowEnd = layout.getLineEnd(lastLine);
            }

            int[] window = SyntaxHighlightPlanner.visibleWindow(
                    length, windowStart, windowEnd, HIGHLIGHT_CHAR_MARGIN);
            window = SyntaxHighlightPlanner.alignToWholeLines(editable, window[0], window[1]);
            windowStart = window[0];
            windowEnd = window[1];
            if (windowStart >= windowEnd) return;
            if (windowEnd - windowStart > MAX_HIGHLIGHT_WINDOW_CHARS) {
                windowEnd = Math.min(length, windowStart + MAX_HIGHLIGHT_WINDOW_CHARS);
            }

            String source = editable.subSequence(windowStart, windowEnd).toString();
            List<int[]> ranges = new ArrayList<>();

            if (isCurrentCMode()) {
                ranges.addAll(SyntaxHighlightPlanner.collectRanges(
                        source, C_PATTERN, 0xFF80CBC4, MAX_KEYWORD_SPANS));
                ranges.addAll(SyntaxHighlightPlanner.collectRanges(
                        source, C_PREPROCESSOR_PATTERN, 0xFFBA68C8, MAX_PREPROCESSOR_SPANS));
                ranges.addAll(SyntaxHighlightPlanner.collectRanges(
                        source, C_NUMBER_PATTERN, 0xFFFFB74D, MAX_NUMBER_SPANS));
                ranges.addAll(SyntaxHighlightPlanner.collectRanges(
                        source, C_STRING_PATTERN, 0xFFE6EE9C, MAX_STRING_SPANS));
                ranges.addAll(SyntaxHighlightPlanner.collectRanges(
                        source, C_FUNCTION_PATTERN, 0xFF64B5F6, MAX_FUNCTION_SPANS));
                ranges.addAll(SyntaxHighlightPlanner.collectRanges(
                        source, C_COMMENT_PATTERN, 0xFF7F8C8D, MAX_COMMENT_SPANS));
            } else {
                ranges.addAll(SyntaxHighlightPlanner.collectRanges(
                        source, ASM_PATTERN, 0xFF80CBC4, MAX_KEYWORD_SPANS));
                ranges.addAll(SyntaxHighlightPlanner.collectRanges(
                        source, ASM_DIRECTIVE_PATTERN, 0xFFBA68C8, MAX_PREPROCESSOR_SPANS));
                ranges.addAll(SyntaxHighlightPlanner.collectRanges(
                        source, ASM_LABEL_PATTERN, 0xFF64B5F6, MAX_FUNCTION_SPANS));
                ranges.addAll(SyntaxHighlightPlanner.collectRanges(
                        source, ASM_NUMBER_PATTERN, 0xFFFFB74D, MAX_NUMBER_SPANS));
                ranges.addAll(SyntaxHighlightPlanner.collectRanges(
                        source, ASM_STRING_PATTERN, 0xFFE6EE9C, MAX_STRING_SPANS));
                ranges.addAll(SyntaxHighlightPlanner.collectRanges(
                        source, ASM_COMMENT_PATTERN, 0xFF7F8C8D, MAX_COMMENT_SPANS));
            }

            for (int[] range : ranges) {
                int spanStart = windowStart + range[0];
                int spanEnd = windowStart + range[1];
                if (spanStart < 0 || spanEnd > editable.length() || spanStart >= spanEnd) continue;
                ForegroundColorSpan span = new ForegroundColorSpan(range[2]);
                editable.setSpan(span, spanStart, spanEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                activeHighlightSpans.add(span);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "No se pudo aplicar el resaltado de sintaxis", e);
        } finally {
            isApplyingHighlight = false;
        }
    }

    private boolean isCurrentCMode() {
        if (currentPort != null && !currentPort.hasAsmMode) {
            return true;
        }
        return currentModeIsC;
    }

    /**
     * Carga el intersticial bajo demanda (al abrir el visor HEX), no al
     * arrancar. Precargarlo al inicio hacía que caducara antes de que el
     * usuario cerrara el visor y que el show rate cayera al 14%.
     */
    private void loadInterstitialAd() {
        // No cargar intersticiales si los anuncios fueron eliminados
        if (isProActive()) return;
        if (!ConsentManager.canRequestAds()) return;
        if (mInterstitialLoading || isInterstitialFresh()) return;

        mInterstitialLoading = true;
        AdRequest adRequest = new AdRequest.Builder().build();
        InterstitialAd.load(this, getString(R.string.ad_interstitial_id), adRequest,
            new InterstitialAdLoadCallback() {
                @Override
                public void onAdLoaded(@NonNull InterstitialAd interstitialAd) {
                    mInterstitialAd = interstitialAd;
                    mInterstitialLoadedAt = System.currentTimeMillis();
                    mInterstitialLoading = false;
                    Log.d(TAG, "Interstitial ad loaded.");
                }
                @Override
                public void onAdFailedToLoad(@NonNull LoadAdError loadAdError) {
                    mInterstitialAd = null;
                    mInterstitialLoadedAt = 0;
                    mInterstitialLoading = false;
                    Log.d(TAG, "Interstitial ad failed to load: " + loadAdError.getMessage());
                }
            });
    }

    private boolean isInterstitialFresh() {
        return mInterstitialAd != null
                && mInterstitialLoadedAt > 0
                && System.currentTimeMillis() - mInterstitialLoadedAt < INTERSTITIAL_TTL_MS;
    }

    /** Hay un intersticial listo y ya pasó el tiempo mínimo entre anuncios. */
    private boolean canShowInterstitialNow() {
        return !isProActive()
                && ConsentManager.canRequestAds()
                && isInterstitialFresh()
                && System.currentTimeMillis() - mLastInterstitialShownAt >= INTERSTITIAL_COOLDOWN_MS;
    }

    /**
     * Muestra el intersticial ya cargado. El banner se restaura cuando el
     * anuncio a pantalla completa se cierra, no antes.
     */
    private boolean showInterstitialIfAvailable() {
        if (isFinishing() || isDestroyed() || !canShowInterstitialNow()) {
            return false;
        }
        final InterstitialAd ad = mInterstitialAd;
        mInterstitialAd = null;
        mInterstitialLoadedAt = 0;
        mLastInterstitialShownAt = System.currentTimeMillis();

        ad.setFullScreenContentCallback(new FullScreenContentCallback() {
            @Override
            public void onAdDismissedFullScreenContent() {
                restoreBannerAfterFullScreen();
            }

            @Override
            public void onAdFailedToShowFullScreenContent(@NonNull com.google.android.gms.ads.AdError adError) {
                restoreBannerAfterFullScreen();
            }
        });
        ad.show(this);
        return true;
    }

    /** Vuelve a mostrar el banner si la app sigue mostrando anuncios. */
    private void restoreBannerAfterFullScreen() {
        if (binding == null || isFinishing() || isDestroyed()) {
            return;
        }
        if (isProActive() || !ConsentManager.canRequestAds()) {
            binding.bannerContainer.setVisibility(View.GONE);
            return;
        }
        binding.bannerContainer.setVisibility(mBannerLoaded ? View.VISIBLE : View.GONE);
    }

    private void initResources() {
        executeAsync(() -> {
            boolean extracted = AssetExtractor.areAssetsExtracted(this);
            if (!extracted) {
                postToUi(() -> binding.loadingOverlay.setVisibility(View.VISIBLE));
                log(getString(R.string.log_preparing_resources));
                AssetExtractor.clearStaleSdccShare(getFilesDir());
                boolean success = AssetExtractor.extractAssets(this, "data/data/com.diamon.ptc/files/usr", new File(getFilesDir(), "usr"), true);
                if (success) {
                    AssetExtractor.markAssetsExtracted(this);
                }
                log(getString(success ? R.string.log_resources_extracted : R.string.log_resources_extract_error));
            }
            if (sdcc != null) {
                sdcc.setupSymlinks();
            }
            loadDeviceList();
            // Ocultar el overlay antes de pedir el consentimiento UMP.
            postToUi(() -> binding.loadingOverlay.setVisibility(View.GONE));
            postToUi(this::onResourcesReady);
        });
    }

    // ═══════════════════════════════════════════════════════════════════
    // Multi-port architecture management
    // ═══════════════════════════════════════════════════════════════════

    private void setupArchitectureSpinner() {
        String[] families = PortRegistry.getFamilyNames();
        ArrayAdapter<String> archAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, families);
        archAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spinnerArch.setAdapter(archAdapter);

        int savedArch = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getInt(KEY_SELECTED_ARCH, 0);
        if (savedArch >= 0 && savedArch < families.length) {
            binding.spinnerArch.setSelection(savedArch);
        }

        binding.spinnerArch.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putInt(KEY_SELECTED_ARCH, position).apply();
                onArchitectureChanged(position);
            }
            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        // El Spinner no siempre dispara onItemSelected al recuperar la selección
        // guardada; se aplica explícitamente para dejar visibles los controles
        // de la arquitectura activa.
        onArchitectureChanged(savedArch);
    }

    private void onArchitectureChanged(int portIndex) {
        PortConfig nextPort = PortRegistry.getPort(portIndex);
        String nextArchKey = architectureKey(nextPort);
        boolean nextIsC = savedLanguageIsC(nextArchKey, nextPort);
        String nextWorkspaceKey = workspaceKey(nextArchKey, nextPort, nextIsC);
        boolean workspaceChanged = !nextWorkspaceKey.equals(activeWorkspaceKey);
        if (workspaceChanged) {
            persistActiveProject();
            activeArchKey = nextArchKey;
            currentPort = nextPort;
            currentModeIsC = nextIsC;
            activeWorkspaceKey = nextWorkspaceKey;
            activeProject = null;
            loadActiveProjectForWorkspace();
        } else {
            currentPort = nextPort;
            activeArchKey = nextArchKey;
        }

        // Sub-architecture spinner
        if (currentPort.hasSubArchitectures()) {
            binding.rowSubArch.setVisibility(View.VISIBLE);
            binding.dividerSubArch.setVisibility(View.VISIBLE);
            ArrayAdapter<String> subAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, currentPort.subArchLabels);
            subAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            binding.spinnerSubArch.setAdapter(subAdapter);

            if (currentSubArchIndex < 0
                    || currentSubArchIndex >= currentPort.subArchLabels.length) {
                currentSubArchIndex = 0;
            }
            binding.spinnerSubArch.setSelection(currentSubArchIndex);
            binding.spinnerSubArch.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                    currentSubArchIndex = position;
                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putInt(KEY_SELECTED_SUB_ARCH, position).apply();
                    if (currentPort.hasDeviceSelector()) {
                        loadDeviceList();
                    } else {
                        ModuleState state = getCurrentState();
                        if (state.activeFile != null && state.files.containsKey(state.activeFile)) {
                            String currentContent = state.files.get(state.activeFile);
                            if (isDefaultSampleCode(currentContent)) {
                                String newCode = PortRegistry.getSampleCode(currentPort, currentSubArchIndex, null, isCurrentCMode());
                                if (newCode != null && !newCode.isEmpty()) {
                                    state.files.put(state.activeFile, newCode);
                                    binding.editAsm.setText(newCode);
                                    binding.editAsm.setSelection(binding.editAsm.getText().length());
                                    refreshEditorHighlighting();
                                    updateLineNumbers();
                                    scheduleProjectAutosave();
                                }
                            }
                        }
                    }
                }
                @Override
                public void onNothingSelected(android.widget.AdapterView<?> parent) {}
            });
        } else {
            binding.rowSubArch.setVisibility(View.GONE);
            binding.dividerSubArch.setVisibility(View.GONE);
            currentSubArchIndex = 0;
        }

        // Device selector
        if (currentPort.hasDeviceSelector()) {
            binding.rowDevice.setVisibility(View.VISIBLE);
            binding.dividerDevice.setVisibility(View.VISIBLE);
            binding.labelDevice.setText(currentPort.hasAsmMode ? getString(R.string.label_pic) : getString(R.string.label_device));
            loadDeviceList();
        } else {
            binding.rowDevice.setVisibility(View.GONE);
            binding.dividerDevice.setVisibility(View.GONE);
        }

        // Language toggle (ASM/C) — only for PIC
        if (currentPort.hasAsmMode) {
            binding.rowLanguage.setVisibility(View.VISIBLE);
            binding.dividerLanguage.setVisibility(View.VISIBLE);
        } else {
            binding.rowLanguage.setVisibility(View.GONE);
            binding.dividerLanguage.setVisibility(View.GONE);
            currentModeIsC = true;
        }

        // Update button text and editor hint
        if (currentPort.hasAsmMode && !currentModeIsC) {
            binding.btnAssemble.setText(getString(R.string.btn_assemble));
            binding.editAsm.setHint(currentPort.editorHintAsm != null ? currentPort.editorHintAsm : getString(R.string.hint_editor_asm));
        } else {
            binding.btnAssemble.setText(getString(R.string.btn_compile));
            binding.editAsm.setHint(currentPort.editorHintC != null ? currentPort.editorHintC : getString(R.string.hint_editor_c));
        }

        // Si el archivo activo contiene solo código de ejemplo o está vacío, cargar el template del nuevo puerto
        ModuleState state = getCurrentState();
        if (state.activeFile != null && state.files.containsKey(state.activeFile)) {
            String currentContent = state.files.get(state.activeFile);
            if (isDefaultSampleCode(currentContent)) {
                String newCode = PortRegistry.getSampleCode(currentPort, currentSubArchIndex, null, isCurrentCMode());
                if (newCode != null && !newCode.isEmpty()) {
                    state.files.put(state.activeFile, newCode);
                    scheduleProjectAutosave();
                }
            }
        }

        renderCurrentModule();
    }

    private boolean isDefaultSampleCode(String content) {
        return PortRegistry.isDefaultSampleCode(content);
    }

    private void loadDeviceList() {
        if (currentPort == null || !currentPort.hasDeviceSelector()) return;

        executeAsync(() -> {
            File headerDir;
            String extension;
            String prefix;
            boolean upperCase;

            if (currentPort.hasAsmMode) {
                if (isCurrentCMode()) {
                    String subDir = (currentSubArchIndex == 1) ? "pic16" : "pic14";
                    headerDir = new File(getFilesDir(), "usr/share/sdcc/non-free/include/" + subDir);
                    extension = ".h";
                    prefix = "pic";
                    upperCase = true;
                } else {
                    headerDir = new File(getFilesDir(), "usr/share/gputils/header");
                    extension = ".inc";
                    prefix = "p";
                    upperCase = true;
                }
            } else {
                headerDir = new File(getFilesDir(), "usr/share/" + currentPort.headerIncludeDir);
                extension = currentPort.headerExtension;
                prefix = currentPort.headerPrefix;
                upperCase = currentPort.headerUpperCase;
            }

            List<String> devices = new ArrayList<>();
            String[] files = headerDir.list();
            if (files != null) {
                for (String file : files) {
                    if (file.toLowerCase(Locale.US).endsWith(extension.toLowerCase(Locale.US))) {
                        String name = file.substring(0, file.length() - extension.length());
                        if (prefix != null && !prefix.isEmpty()
                                && name.toLowerCase(Locale.US).startsWith(prefix.toLowerCase(Locale.US))) {
                            name = name.substring(prefix.length());
                        }
                        if (upperCase) {
                            name = name.toUpperCase(Locale.US);
                        }
                        if (name.isEmpty() || PortRegistry.isNonDeviceHeader(currentPort, name)) {
                            continue;
                        }
                        if (currentPort.hasAsmMode && !isCurrentCMode()) {
                            if (currentSubArchIndex == 1) {
                                if (!name.startsWith("18")) continue;
                            } else {
                                if (name.startsWith("18")) continue;
                            }
                        }
                        devices.add(name);
                    }
                }
            }

            Collections.sort(devices);
            String effectiveDefaultDevice = currentPort.defaultDevice;
            if (currentPort.hasAsmMode && currentSubArchIndex == 1) {
                effectiveDefaultDevice = "18F4550";
            }
            if (devices.isEmpty() && effectiveDefaultDevice != null) {
                devices.add(effectiveDefaultDevice);
            }

            List<String> finalDevices = devices;
            String fallbackDevice = effectiveDefaultDevice;
            postToUi(() -> {
                ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, finalDevices);
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                binding.spinnerPic.setAdapter(adapter);

                String savedDevice = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(KEY_SELECTED_PIC, null);
                int index = -1;
                if (savedDevice != null) {
                    for (int i = 0; i < finalDevices.size(); i++) {
                        if (finalDevices.get(i).equalsIgnoreCase(savedDevice)) {
                            index = i;
                            break;
                        }
                    }
                }
                if (index < 0 && fallbackDevice != null) {
                    for (int i = 0; i < finalDevices.size(); i++) {
                        if (finalDevices.get(i).equalsIgnoreCase(fallbackDevice)) {
                            index = i;
                            break;
                        }
                    }
                }
                if (index < 0 && !finalDevices.isEmpty()) index = 0;
                if (index >= 0) {
                    binding.spinnerPic.setSelection(index);
                    String selected = adapter.getItem(index);
                    if (selected != null) {
                        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                                .edit()
                                .putString(KEY_SELECTED_PIC, selected)
                                .apply();
                        updateSampleCodeForDevice(selected);
                    }
                }

                binding.spinnerPic.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                        String selected = adapter.getItem(position);
                        if (selected == null) return;
                        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                                .edit()
                                .putString(KEY_SELECTED_PIC, selected)
                                .apply();
                        updateSampleCodeForDevice(selected);
                    }
                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {}
                });
            });
        });
    }

    private void updateSampleCodeForDevice(String selectedDevice) {
        if (currentPort == null || selectedDevice == null || selectedDevice.isEmpty()) {
            return;
        }
        ModuleState state = getCurrentState();
        if (state.activeFile == null || !state.files.containsKey(state.activeFile)) {
            return;
        }
        String content = state.files.get(state.activeFile);
        if (!isDefaultSampleCode(content)) {
            return;
        }
        String newCode = PortRegistry.getSampleCode(currentPort, currentSubArchIndex, selectedDevice, isCurrentCMode());
        if (newCode != null && !newCode.equals(content)) {
            state.files.put(state.activeFile, newCode);
            binding.editAsm.setText(newCode);
            binding.editAsm.setSelection(binding.editAsm.getText().length());
            refreshEditorHighlighting();
            updateLineNumbers();
            scheduleProjectAutosave();
        }
    }

    private void assembleCode() {
        if (isTerminalMinimized) {
            toggleTerminalMinimize();
        }
        saveActiveEditorContent();
        ModuleState state = getCurrentState();

        if (state.files.isEmpty()) {
            log(getString(R.string.log_no_files_to_compile));
            return;
        }

        if (!hasAtLeastOneNonEmptySource(state)) {
            log(getString(R.string.log_no_valid_input_files));
            return;
        }

        if (!runToolchainPreflightChecks(isCurrentCMode())) {
            log(getString(R.string.log_preflight_failed));
            return;
        }

        String selectedDevice = getSelectedDevice();

        String projectName = activeProjectName();

        File projectDir = activeProjectDir();
        if (!projectDir.exists() && !projectDir.mkdirs()) {
            log(getString(R.string.log_cant_create_project_dir));
            return;
        }

        // Limpiar archivos anteriores para asegurar una compilación limpia
        cleanupProjectDir(projectDir);

        LinkedHashMap<String, String> snapshotFiles = new LinkedHashMap<>(state.files);
        for (String fileName : snapshotFiles.keySet()) {
            boolean saved = FileManager.writeToFile(new File(projectDir, fileName), snapshotFiles.get(fileName));
            if (!saved) {
                log(getString(R.string.log_cant_save_source, fileName));
                return;
            }
        }

        if (currentPort != null && currentPort.hasAsmMode && !currentModeIsC) {
            assembleAsmProject(projectDir, selectedDevice != null ? selectedDevice : "16F628A", snapshotFiles, state.activeFile, projectName);
        } else {
            compileCProject(projectDir, selectedDevice, snapshotFiles, state.activeFile, projectName);
        }
    }

    private void cleanupProjectDir(File projectDir) {
        File[] files = projectDir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String name = f.getName().toLowerCase(Locale.US);
            if (name.endsWith(".hex") || name.endsWith(".o") || name.endsWith(".rel") || name.endsWith(".ihx") || name.endsWith(".cod")) {
                f.delete();
            }
        }
    }

    private boolean hasAtLeastOneNonEmptySource(ModuleState state) {
        for (String content : state.files.values()) {
            if (content != null && !content.trim().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private boolean runToolchainPreflightChecks(boolean forCModule) {
        List<String> issues = forCModule ? sdcc.getSetupIssues() : gpUtils.getSetupIssues();
        if (issues.isEmpty()) {
            return true;
        }
        for (String issue : issues) {
            log(getString(R.string.log_precheck_issue, issue));
        }
        return false;
    }

    private void assembleAsmProject(File projectDir, String selectedPic, LinkedHashMap<String, String> snapshotFiles,
                                    String activeFileName, String projectName) {
        executeAsync(() -> {
            isCompiling = true;
            startBuildLogCapture();
            boolean succeeded = false;
            try {
                List<String> asmFiles = collectSourceFiles(snapshotFiles, ".asm");
                if (asmFiles.isEmpty()) {
                    log(getString(R.string.log_add_asm_source));
                    return;
                }

                String projectMain = projectName + ".asm";
                String preferredEntry = (activeFileName != null && activeFileName.endsWith(".asm")) 
                                        ? activeFileName 
                                        : projectMain;
                                        
                prioritizeMainSource(asmFiles, preferredEntry);

                String outputBaseName = projectName;

                List<String> objectFiles = new ArrayList<>();
                for (String asmFile : asmFiles) {
                    if (!new File(projectDir, asmFile).exists()) {
                        log(getString(R.string.log_source_not_found, asmFile));
                        return;
                    }

                    List<String> visibleArgs = new ArrayList<>(Arrays.asList(
                            "-c",
                            "-p", selectedPic.toLowerCase(Locale.US),
                            asmFile
                    ));

                    List<String> extraArgs = new ArrayList<>(Arrays.asList(
                            "-I", projectDir.getAbsolutePath()
                    ));

                    log("$ gpasm " + String.join(" ", visibleArgs));
                    int exitCode = gpUtils.executeGpasmStreaming(projectDir, visibleArgs, extraArgs, this::logRaw);

                    if (exitCode != 0) {
                        log(getString(R.string.log_gpasm_failed, asmFile, exitCode));
                        return;
                    }

                    String objectName = getBaseName(asmFile) + ".o";
                    File objectFile = new File(projectDir, objectName);
                    if (!objectFile.exists()) {
                        log(getString(R.string.log_object_not_generated, objectName));
                        return;
                    }
                    objectFiles.add(objectName);
                }

                if (objectFiles.isEmpty()) {
                    log(getString(R.string.log_no_asm_objects_to_link));
                    return;
                }

                List<String> linkArgs = new ArrayList<>();
                linkArgs.add("-o");
                linkArgs.add(outputBaseName + ".hex");
                linkArgs.addAll(objectFiles);

                log("$ gplink " + String.join(" ", linkArgs));
                int linkResult = gpUtils.executeGplinkStreaming(projectDir, linkArgs, null, this::logRaw);
                if (linkResult != 0) {
                    log(getString(R.string.log_gplink_failed, linkResult));
                    return;
                }

                applyOptionalPostProcessing(projectDir, outputBaseName);
                succeeded = checkGenerationSuccess(projectDir, ".hex", false);
            } finally {
                publishCapturedBuildLog(projectDir, projectName, false, selectedPic, succeeded);
                isCompiling = false;
            }
        });
    }

    private void compileCProject(File projectDir, String selectedDevice, LinkedHashMap<String, String> snapshotFiles,
                                 String activeFileName, String projectName) {
        executeAsync(() -> {
            isCompiling = true;
            startBuildLogCapture();
            boolean succeeded = false;
            try {
                List<String> cFiles = collectSourceFiles(snapshotFiles, ".c");

                if (cFiles.isEmpty()) {
                    log(getString(R.string.log_add_c_source));
                    return;
                }

                String arch;
                if (currentPort != null && currentPort.hasAsmMode) {
                    // PIC: auto-detect pic16 or pic14 based on device name or sub-arch
                    if (selectedDevice != null && selectedDevice.toUpperCase(Locale.US).startsWith("18")) {
                        arch = "pic16";
                    } else if (currentSubArchIndex == 1) {
                        arch = "pic16";
                    } else {
                        arch = "pic14";
                    }
                } else if (currentPort != null) {
                    arch = currentPort.resolveArch(currentSubArchIndex);
                } else {
                    arch = "pic14";
                }

                if (currentPort != null && currentPort.hasAsmMode && selectedDevice != null && !selectedDevice.isEmpty()) {
                    File devHeader = new File(getFilesDir(), "usr/share/sdcc/non-free/include/" + arch + "/pic" + selectedDevice.toLowerCase(Locale.US) + ".h");
                    if (!devHeader.exists()) {
                        log(getString(R.string.log_sdcc_device_not_supported, selectedDevice, arch));
                        return;
                    }
                }
                
                String projectMain = projectName + ".c";
                String preferredEntry = (activeFileName != null && activeFileName.endsWith(".c")) 
                                        ? activeFileName 
                                        : projectMain;
                prioritizeMainSource(cFiles, preferredEntry);

                String outputBaseName = projectName;
                
                List<String> objFiles = new ArrayList<>();
                for (String cFile : cFiles) {
                    if (!new File(projectDir, cFile).exists()) {
                        log(getString(R.string.log_source_not_found, cFile));
                        return;
                    }

                    List<String> visibleArgs = new ArrayList<>();
                    visibleArgs.add("-m" + arch);
                    if (currentPort != null && currentPort.hasProcessorFlag && selectedDevice != null && !selectedDevice.isEmpty()) {
                        visibleArgs.add("-p" + selectedDevice.toLowerCase(Locale.US));
                    }
                    if (currentPort != null && currentPort.useNonFree) {
                        visibleArgs.add("--use-non-free");
                    }
                    visibleArgs.add("-c");
                    visibleArgs.add(cFile);

                    List<String> extraArgs = new ArrayList<>(Arrays.asList(
                            "-I" + projectDir.getAbsolutePath()
                    ));

                    log("$ sdcc " + String.join(" ", visibleArgs));
                    int compileResult = sdcc.executeSdccStreaming(projectDir, visibleArgs, extraArgs, this::logRaw);
                    
                    if (compileResult != 0) {
                        log(getString(R.string.log_sdcc_compile_failed, cFile, compileResult));
                        return;
                    }

                    String baseName = getBaseName(cFile);
                    File objFile = new File(projectDir, baseName + ".o");
                    
                    // Si no encontramos el .o, buscar .rel
                    if (!objFile.exists()) {
                         File relFile = new File(projectDir, baseName + ".rel");
                         if (relFile.exists()) {
                             objFile = relFile;
                         }
                    }

                    if (!objFile.exists()) {
                        log(getString(R.string.log_sdcc_object_not_generated, cFile));
                        return;
                    }
                    
                    objFiles.add(objFile.getName());
                }

                if (objFiles.isEmpty()) {
                    log(getString(R.string.log_no_c_objects_to_link));
                    return;
                }

                List<String> linkArgs = new ArrayList<>();
                linkArgs.add("-m" + arch);
                if (currentPort != null && currentPort.hasProcessorFlag && selectedDevice != null && !selectedDevice.isEmpty()) {
                    linkArgs.add("-p" + selectedDevice.toLowerCase(Locale.US));
                }
                if (currentPort != null && currentPort.useNonFree) {
                    linkArgs.add("--use-non-free");
                }
                boolean isPic = currentPort != null && currentPort.hasAsmMode;
                if (!isPic && currentPort != null && currentPort.outputFormat != null) {
                    for (String opt : currentPort.outputFormat.trim().split("\\s+")) {
                        if (!opt.isEmpty()) {
                            linkArgs.add(opt);
                        }
                    }
                }
                if ("mcs51".equalsIgnoreCase(arch)) {
                    int iramSize = (selectedDevice != null && selectedDevice.toLowerCase(Locale.US).contains("8051")) ? 128 : 256;
                    if (!linkArgs.contains("--iram-size")) {
                        linkArgs.add("--iram-size");
                        linkArgs.add(String.valueOf(iramSize));
                    }
                }
                linkArgs.addAll(objFiles);
                linkArgs.add("-o");
                linkArgs.add(outputBaseName + ".hex");

                // Add architecture-specific library paths for SDCC linker
                File sdccLibDir = new File(getFilesDir(), "usr/share/sdcc/lib");
                File sdccNonFreeLibDir = new File(getFilesDir(), "usr/share/sdcc/non-free/lib");
                List<String> extraLinkArgs = new ArrayList<>(Arrays.asList(
                        "-I" + projectDir.getAbsolutePath()
                ));
                // Add arch-specific lib paths (e.g., lib/small for mcs51, lib/z80, etc.)
                File archLib = "mcs51".equalsIgnoreCase(arch)
                        ? new File(sdccLibDir, "small")
                        : new File(sdccLibDir, arch);
                if (archLib.exists()) {
                    extraLinkArgs.add("-L" + archLib.getAbsolutePath());
                }
                File archNonFreeLib = "mcs51".equalsIgnoreCase(arch)
                        ? new File(sdccNonFreeLibDir, "small")
                        : new File(sdccNonFreeLibDir, arch);
                if (archNonFreeLib.exists()) {
                    extraLinkArgs.add("-L" + archNonFreeLib.getAbsolutePath());
                }

                log("$ sdcc " + String.join(" ", linkArgs));
                int result = sdcc.executeSdccStreaming(projectDir, linkArgs, extraLinkArgs, this::logRaw);
                if (result != 0) {
                    log(getString(R.string.log_sdcc_link_failed, result));
                    return;
                }

                // Normalizar salidas
                normalizeCOutputArtifacts(projectDir, outputBaseName);
                applyOptionalPostProcessing(projectDir, outputBaseName);
                succeeded = checkGenerationSuccess(projectDir, ".hex", true);
            } finally {
                publishCapturedBuildLog(projectDir, projectName, true, selectedDevice, succeeded);
                isCompiling = false;
            }
        });
    }

    private List<String> collectSourceFiles(LinkedHashMap<String, String> snapshotFiles, String extension) {
        List<String> sources = new ArrayList<>();
        for (String file : snapshotFiles.keySet()) {
            if (file.toLowerCase(Locale.US).endsWith(extension) && !snapshotFiles.getOrDefault(file, "").trim().isEmpty()) {
                sources.add(file);
            }
        }
        return sources;
    }

    private void prioritizeMainSource(List<String> sourceFiles, String preferredFileName) {
        if (preferredFileName == null) {
            return;
        }
        for (int i = 0; i < sourceFiles.size(); i++) {
            if (sourceFiles.get(i).equalsIgnoreCase(preferredFileName)) {
                if (i > 0) {
                    String main = sourceFiles.remove(i);
                    sourceFiles.add(0, main);
                }
                return;
            }
        }
    }

    private String getBaseName(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private boolean didCommandFail(String commandOutput) {
        Matcher matcher = Pattern.compile("Código de salida:\\s*(-?\\d+)").matcher(commandOutput == null ? "" : commandOutput);
        if (!matcher.find()) {
            return true;
        }
        try {
            return Integer.parseInt(matcher.group(1)) != 0;
        } catch (NumberFormatException e) {
            return true;
        }
    }

    private void normalizeCOutputArtifacts(File projectDir, String outputBaseName) {
        File hexTarget = new File(projectDir, outputBaseName + ".hex");
        
        // Buscar cualquier .ihx o .HEX que coincida con lo que SDCC pudo haber generado
        File[] files = projectDir.listFiles();
        if (files == null) return;

        for (File f : files) {
            String name = f.getName();
            if (name.equalsIgnoreCase(outputBaseName + ".ihx") || 
                name.equalsIgnoreCase(outputBaseName + ".HEX")) {
                
                if (!name.equals(hexTarget.getName())) {
                     if (hexTarget.exists()) hexTarget.delete();
                     f.renameTo(hexTarget);
                     log(getString(R.string.log_renamed_output, name, hexTarget.getName()));
                }
            }
        }
    }

    private boolean checkGenerationSuccess(File projectDir, String extension, boolean isCModule) {
        File[] files = projectDir.listFiles();
        if (files == null) {
            log(getString(R.string.log_no_output_found, extension));
            return false;
        }

        List<String> generatedFiles = new ArrayList<>();
        File expectedFile = null;
        
        for (File file : files) {
            String lowerName = file.getName().toLowerCase(Locale.US);
            if (lowerName.endsWith(extension)) {
                 expectedFile = file;
            }
            if (lowerName.endsWith(".hex") || lowerName.endsWith(".ihx") || lowerName.endsWith(".cod") || lowerName.endsWith(".lst")
                    || lowerName.endsWith(".asm") || lowerName.endsWith(".c") || lowerName.endsWith(".inc")
                    || lowerName.endsWith(".h") || lowerName.endsWith(".rel") || lowerName.endsWith(".o")) {
                generatedFiles.add(file.getName());
            }
        }

        Collections.sort(generatedFiles);
        if (!generatedFiles.isEmpty()) {
            log(getString(R.string.log_project_files, TextUtils.join(", ", generatedFiles)));
        }

        if (expectedFile != null) {
            log(getString(isCModule ? R.string.log_compile_success : R.string.log_assemble_success));
            log(getString(R.string.log_generated_output, expectedFile.getName()));
            return true;
        }
        log(getString(R.string.log_no_expected_output, extension));
        return false;
    }

    private void startBuildLogCapture() {
        synchronized (activeBuildLog) {
            activeBuildLog.setLength(0);
        }
        capturingBuildLog = true;
    }

    private void appendCapturedBuildLog(String text) {
        if (!capturingBuildLog || text == null || text.isEmpty()) {
            return;
        }
        synchronized (activeBuildLog) {
            if (activeBuildLog.length() < 256 * 1024) {
                activeBuildLog.append(text);
            }
        }
    }

    private void publishCapturedBuildLog(File projectDir,
                                         String projectName,
                                         boolean isCModule,
                                         String targetDevice,
                                         boolean succeeded) {
        capturingBuildLog = false;
        String captured;
        synchronized (activeBuildLog) {
            captured = activeBuildLog.toString();
            activeBuildLog.setLength(0);
        }
        StringBuilder header = new StringBuilder();
        header.append("Proyecto: ").append(projectName == null ? "" : projectName).append('\n');
        header.append("Modo: ").append(isCModule ? "C (SDCC)" : "ASM (GPUTILS)").append('\n');
        if (targetDevice != null && !targetDevice.trim().isEmpty()) {
            header.append("Dispositivo: ").append(targetDevice.trim()).append('\n');
        }
        header.append("Resultado: ").append(succeeded ? "OK" : "ERROR").append('\n');
        header.append("Fecha: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())).append('\n');
        header.append("---\n");
        header.append(captured);

        String fullLog = header.toString();
        if (projectDir != null) {
            FileManager.writeToFile(new File(projectDir, RemoteAgentRuntime.BUILD_LOG_FILE), fullLog);
        }
        RemoteAgentRuntime.get().publishBuildLog(fullLog);
    }

    /**
     * Carpeta del proyecto activo. El identificador de carpeta es estable y no
     * cambia cuando el usuario edita el nombre visible.
     */
    private File activeProjectDir() {
        if (activeProject != null) {
            return activeProject.dir;
        }
        File fallback = new File(new File(getFilesDir(), WORKSPACE_DIR), "tmp");
        if (!fallback.exists()) {
            //noinspection ResultOfMethodCallIgnored
            fallback.mkdirs();
        }
        return fallback;
    }

    private String activeProjectName() {
        return activeProject == null ? "tmp" : activeProject.name;
    }

    /** Nombre visible saneado: solo letras, números y guion bajo. */
    private String normalizeProjectName(String name) {
        String clean = ProjectStore.sanitizeId(name);
        // Evita proyectos llamados solo "_" cuando la entrada no aporta letras
        // ni números (por ejemplo "!!!") y mantiene el identificador igual al
        // nombre visible para que el archivo principal siempre coincida.
        if (clean.isEmpty() || !clean.matches(".*[A-Za-z0-9].*")) {
            return "";
        }
        return clean;
    }

    /** Guarda el estado completo del proyecto activo en su espacio de trabajo. */
    private void persistActiveProject() {
        if (projectStore == null || activeProject == null) {
            return;
        }
        if (binding != null && binding.editAsm != null && !pendingRemoteActiveContent) {
            saveActiveEditorContent();
        }
        ProjectStore.Snapshot snapshot = new ProjectStore.Snapshot();
        if (workspaceIsC()) {
            snapshot.cFiles.putAll(cState.files);
            snapshot.activeC = cState.activeFile;
            snapshot.mode = ProjectStore.MODE_C;
        } else {
            snapshot.asmFiles.putAll(asmState.files);
            snapshot.activeAsm = asmState.activeFile;
            snapshot.mode = ProjectStore.MODE_ASM;
        }
        snapshot.subArch = currentSubArchIndex;
        projectStore.save(activeProject, snapshot);
    }

    /**
     * Guarda poco después del último cambio para no escribir el proyecto en
     * cada pulsación del editor.
     */
    private void scheduleProjectAutosave() {
        if (isLoadingProject || projectStore == null) {
            return;
        }
        mainHandler.removeCallbacks(projectAutosaveTask);
        mainHandler.postDelayed(projectAutosaveTask, PROJECT_AUTOSAVE_MS);
    }

    private void cancelProjectAutosave() {
        mainHandler.removeCallbacks(projectAutosaveTask);
    }

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    private void applyOptionalPostProcessing(File projectDir, String outputBaseName) {
        android.content.SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        boolean optPackihx = prefs.getBoolean(KEY_OPT_PACKIHX, false);
        boolean optMakebin = prefs.getBoolean(KEY_OPT_MAKEBIN, false);
        boolean optAutoApply = prefs.getBoolean(KEY_OPT_AUTO_APPLY, true);

        if (!optAutoApply && !optPackihx && !optMakebin) {
            return;
        }

        File hexTarget = new File(projectDir, outputBaseName + ".hex");
        if (!hexTarget.exists()) {
            hexTarget = findFirstWithExtension(projectDir, ".hex");
            if (hexTarget == null) {
                hexTarget = findFirstWithExtension(projectDir, ".ihx");
            }
        }

        if (hexTarget == null || !hexTarget.exists()) {
            return;
        }

        if (optPackihx) {
            log(getString(R.string.log_packihx_started, hexTarget.getName()));
            int packResult = sdcc.executePackihx(projectDir, hexTarget, hexTarget, this::logRaw);
            if (packResult == 0) {
                log(getString(R.string.log_packihx_success, hexTarget.getName()));
            } else {
                log(getString(R.string.log_packihx_failed, packResult));
            }
        }

        if (optMakebin) {
            log(getString(R.string.log_makebin_started, hexTarget.getName()));
            boolean isGameBoy = currentPort != null && "sm83".equalsIgnoreCase(currentPort.sdccArch);
            File binTarget = new File(projectDir, outputBaseName + ".bin");
            int binResult = sdcc.executeMakebin(projectDir, isGameBoy, hexTarget, binTarget, this::logRaw);
            if (binResult == 0 && binTarget.exists()) {
                log(getString(R.string.log_makebin_success, binTarget.getName(), binTarget.length()));
            } else {
                log(getString(R.string.log_makebin_failed, binResult));
            }
        }
    }

    private void showOptionalToolsDialog() {
        android.content.SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_optional_tools, null);

        com.google.android.material.checkbox.MaterialCheckBox chkPackihx = view.findViewById(R.id.chk_packihx);
        com.google.android.material.checkbox.MaterialCheckBox chkMakebin = view.findViewById(R.id.chk_makebin);
        com.google.android.material.checkbox.MaterialCheckBox chkAutoApply = view.findViewById(R.id.chk_auto_apply);

        chkPackihx.setChecked(prefs.getBoolean(KEY_OPT_PACKIHX, false));
        chkMakebin.setChecked(prefs.getBoolean(KEY_OPT_MAKEBIN, false));
        chkAutoApply.setChecked(prefs.getBoolean(KEY_OPT_AUTO_APPLY, true));

        chkPackihx.setOnCheckedChangeListener((btn, isChecked) -> {
            prefs.edit().putBoolean(KEY_OPT_PACKIHX, isChecked).apply();
        });
        chkMakebin.setOnCheckedChangeListener((btn, isChecked) -> {
            prefs.edit().putBoolean(KEY_OPT_MAKEBIN, isChecked).apply();
        });
        chkAutoApply.setOnCheckedChangeListener((btn, isChecked) -> {
            prefs.edit().putBoolean(KEY_OPT_AUTO_APPLY, isChecked).apply();
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_optional_tools_title)
                .setView(view)
                .setPositiveButton(R.string.btn_close, null)
                .create();

        View btnPackihx = view.findViewById(R.id.btn_run_packihx_action);
        if (btnPackihx != null) {
            btnPackihx.setOnClickListener(v -> {
                dialog.dismiss();
                runPackihxNow();
            });
        }

        View btnMakebin = view.findViewById(R.id.btn_run_makebin_action);
        if (btnMakebin != null) {
            btnMakebin.setOnClickListener(v -> {
                dialog.dismiss();
                runMakebinNow();
            });
        }

        View btnSim = view.findViewById(R.id.btn_run_simulator_action);
        if (btnSim instanceof TextView) {
            TextView simulatorButton = (TextView) btnSim;
            if (currentPort == null || !currentPort.supportsSimulation()) {
                simulatorButton.setEnabled(false);
                simulatorButton.setAlpha(0.5f);
                simulatorButton.setText(R.string.btn_simulator_unavailable);
            } else if (PicsimSupport.isPicsim(currentPort.simulatorBinary)) {
                String device = getSelectedDevice();
                String processor = PicsimSupport.normalizeProcessor(device);
                if (!PicsimSupport.isSupported(processor)) {
                    simulatorButton.setEnabled(false);
                    simulatorButton.setAlpha(0.5f);
                    simulatorButton.setText(getString(
                            R.string.btn_simulator_unsupported_device,
                            (device != null && !device.trim().isEmpty())
                                    ? device
                                    : currentPort.familyName));
                } else {
                    simulatorButton.setEnabled(true);
                    simulatorButton.setAlpha(1f);
                    simulatorButton.setText(getString(
                            R.string.btn_run_simulator_with,
                            getString(R.string.simulator_name_picsim)));
                    simulatorButton.setOnClickListener(v -> {
                        dialog.dismiss();
                        runSimulatorNow();
                    });
                }
            } else {
                simulatorButton.setEnabled(true);
                simulatorButton.setAlpha(1f);
                simulatorButton.setText(getString(
                        R.string.btn_run_simulator_with,
                        getString(R.string.simulator_name_ucsim)));
                simulatorButton.setOnClickListener(v -> {
                    dialog.dismiss();
                    runSimulatorNow();
                });
            }
        }

        dialog.show();
    }

    private void runPackihxNow() {
        String projectName = activeProjectName();
        if (projectName == null) {
            log(getString(R.string.log_compile_first));
            return;
        }
        File projectDir = activeProjectDir();
        File hexFile = findFirstWithExtension(projectDir, ".hex");
        if (hexFile == null) {
            hexFile = findFirstWithExtension(projectDir, ".ihx");
        }
        if (hexFile == null || !hexFile.exists()) {
            log(getString(R.string.log_no_hex_for_tool));
            return;
        }

        File finalHex = hexFile;
        executeAsync(() -> {
            log(getString(R.string.log_packihx_started, finalHex.getName()));
            int result = sdcc.executePackihx(projectDir, finalHex, finalHex, this::logRaw);
            if (result == 0) {
                log(getString(R.string.log_packihx_success, finalHex.getName()));
            } else {
                log(getString(R.string.log_packihx_failed, result));
            }
        });
    }

    private void runMakebinNow() {
        String projectName = activeProjectName();
        if (projectName == null) {
            log(getString(R.string.log_compile_first));
            return;
        }
        File projectDir = activeProjectDir();
        File hexFile = findFirstWithExtension(projectDir, ".hex");
        if (hexFile == null) {
            hexFile = findFirstWithExtension(projectDir, ".ihx");
        }
        if (hexFile == null || !hexFile.exists()) {
            log(getString(R.string.log_no_hex_for_tool));
            return;
        }

        File finalHex = hexFile;
        executeAsync(() -> {
            log(getString(R.string.log_makebin_started, finalHex.getName()));
            boolean isGameBoy = currentPort != null && "sm83".equalsIgnoreCase(currentPort.sdccArch);
            File binTarget = new File(projectDir, projectName + ".bin");
            int result = sdcc.executeMakebin(projectDir, isGameBoy, finalHex, binTarget, this::logRaw);
            if (result == 0 && binTarget.exists()) {
                log(getString(R.string.log_makebin_success, binTarget.getName(), binTarget.length()));
            } else {
                log(getString(R.string.log_makebin_failed, result));
            }
        });
    }

    private void runSimulatorNow() {
        if (currentPort == null || !currentPort.supportsSimulation()) {
            String family = (currentPort != null) ? currentPort.familyName : "PIC (Microchip)";
            log(getString(R.string.log_simulator_not_available, family));
            return;
        }
        String projectName = activeProjectName();
        if (projectName == null) {
            log(getString(R.string.log_compile_first));
            return;
        }
        File projectDir = activeProjectDir();
        File hexFile = findFirstWithExtension(projectDir, ".hex");
        if (hexFile == null) {
            hexFile = findFirstWithExtension(projectDir, ".ihx");
        }
        if (hexFile == null || !hexFile.exists()) {
            log(getString(R.string.log_no_hex_for_tool));
            return;
        }

        String simName = currentPort.simulatorBinary;
        String familyName = currentPort.familyName;

        if (PicsimSupport.isPicsim(simName)) {
            String device = getSelectedDevice();
            String processor = PicsimSupport.normalizeProcessor(device);
            if (!PicsimSupport.isSupported(processor)) {
                log(getString(
                        R.string.log_picsim_unsupported_device,
                        (device != null && !device.trim().isEmpty())
                                ? device
                                : familyName));
                return;
            }
            File finalHex = hexFile;
            String deviceLabel = (device != null && !device.trim().isEmpty()) ? device : processor;
            executeAsync(() -> {
                String simLabel = getString(R.string.simulator_name_picsim) + " [" + processor + "]";
                log(getString(R.string.log_simulator_started, simLabel, familyName));
                int result = sdcc.executePicsimStreaming(projectDir, processor, finalHex, 20, this::logRaw);
                if (result == PicsimSupport.RESULT_OK) {
                    log(getString(R.string.log_simulator_finished, 0));
                } else if (result == PicsimSupport.RESULT_INIT_ERROR) {
                    log(getString(R.string.log_picsim_init_failed));
                } else if (result == PicsimSupport.RESULT_INVALID_PROCESSOR) {
                    log(getString(R.string.log_picsim_unsupported_device, deviceLabel));
                } else {
                    log(getString(R.string.log_simulator_failed, getString(R.string.simulator_name_picsim)));
                }
            });
            return;
        }

        File finalHex = hexFile;
        executeAsync(() -> {
            String simLabel = getString(R.string.simulator_name_ucsim) + " (" + simName + ")";
            log(getString(R.string.log_simulator_started, simLabel, familyName));
            int result = sdcc.executeSimulator(projectDir, simName, finalHex, "step 20; state; quit", this::logRaw);
            if (result == 0) {
                log(getString(R.string.log_simulator_finished, result));
            } else {
                log(getString(R.string.log_simulator_failed, simName));
            }
        });
    }

    private void viewGeneratedFile(String extension) {
        String projectName = activeProjectName();
        if (projectName == null) {
            log(getString(R.string.log_compile_first));
            return;
        }

        File projectDir = activeProjectDir();
        File hexTarget = new File(projectDir, projectName + ".hex");
        if (!hexTarget.exists()) hexTarget = findFirstWithExtension(projectDir, ".hex");
        if (hexTarget == null) hexTarget = findFirstWithExtension(projectDir, ".ihx");

        File binTarget = new File(projectDir, projectName + ".bin");
        if (!binTarget.exists()) binTarget = findFirstWithExtension(projectDir, ".bin");

        if (hexTarget != null && hexTarget.exists() && binTarget != null && binTarget.exists()) {
            final File finalHex = hexTarget;
            final File finalBin = binTarget;
            new AlertDialog.Builder(this)
                    .setTitle(R.string.dialog_select_viewer_format)
                    .setItems(new CharSequence[]{
                            getString(R.string.format_hex_file) + " (" + finalHex.getName() + ")",
                            getString(R.string.format_bin_file) + " (" + finalBin.getName() + ")"
                    }, (d, which) -> {
                        if (which == 0) {
                            displayHexOrBinFile(finalHex);
                        } else {
                            displayHexOrBinFile(finalBin);
                        }
                    })
                    .setNegativeButton(R.string.btn_cancel, null)
                    .show();
            return;
        }

        File target = new File(projectDir, projectName + extension);
        if (!target.exists()) {
            target = findFirstWithExtension(projectDir, extension);
        }
        if (target == null && ".hex".equalsIgnoreCase(extension)) {
            target = binTarget;
        }

        if (target == null || !target.exists()) {
            log(getString(R.string.log_no_file_for_project, extension));
            return;
        }

        displayHexOrBinFile(target);
    }

    private void displayHexOrBinFile(File target) {
        if (target.getName().toLowerCase(Locale.US).endsWith(".bin")) {
            try (java.io.FileInputStream fis = new java.io.FileInputStream(target);
                 java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = fis.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                byte[] data = out.toByteArray();
                if (data.length == 0) {
                    log(getString(R.string.log_empty_file, target.getName()));
                    return;
                }
                TreeMap<Integer, Byte> memory = IntelHexParser.parseBinary(data);
                showAdvancedHexViewer(memory);
            } catch (Exception e) {
                log(getString(R.string.log_error_reading_file, target.getName(), e.getMessage()));
            }
        } else if (target.getName().toLowerCase(Locale.US).endsWith(".hex") || target.getName().toLowerCase(Locale.US).endsWith(".ihx")) {
            String content = FileManager.readFile(target);
            if (content.isEmpty()) {
                log(getString(R.string.log_empty_file, target.getName()));
                return;
            }
            TreeMap<Integer, Byte> memory = IntelHexParser.parse(content);
            showAdvancedHexViewer(memory);
        } else {
            String content = FileManager.readFile(target);
            showSimpleTextViewer(target.getName(), content);
        }
    }

    private File findFirstWithExtension(File dir, String extension) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File file : files) {
            if (file.getName().toLowerCase(Locale.US).endsWith(extension)) {
                return file;
            }
        }
        return null;
    }

    private void showSimpleTextViewer(String title, String content) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(content)
                .setPositiveButton(getString(R.string.btn_close), null)
                .show();
    }

    private void showAdvancedHexViewer(String content) {
        TreeMap<Integer, Byte> memory = IntelHexParser.parse(content);
        showAdvancedHexViewer(memory);
    }

    private void showAdvancedHexViewer(TreeMap<Integer, Byte> memory) {
        View popupView = LayoutInflater.from(this).inflate(R.layout.popup_hex_viewer, null);
        PopupWindow popupWindow = new PopupWindow(
                popupView,
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                true);

        // El popup ocupa toda la pantalla y tapa el banner: se oculta para no
        // contar impresiones que el usuario no puede ver ni clics accidentales.
        if (binding != null) {
            binding.bannerContainer.setVisibility(View.GONE);
        }
        // Cargar el intersticial justo ahora: el usuario pasará unos segundos
        // leyendo el HEX y el anuncio estará listo al cerrar el visor.
        loadInterstitialAd();
        popupWindow.setOnDismissListener(() -> {
            if (canShowInterstitialNow()) {
                // Se mantiene el banner oculto y se restaura al cerrar el
                // anuncio a pantalla completa.
                mainHandler.post(this::showInterstitialIfAvailable);
            } else {
                restoreBannerAfterFullScreen();
            }
        });

        ListView listView = popupView.findViewById(R.id.list_hex);
        List<String[]> rows = new ArrayList<>();
        if (!memory.isEmpty()) {
            List<Integer> addresses = new ArrayList<>(memory.keySet());
            Collections.sort(addresses);

            int currentStartAddr = addresses.get(0);
            List<Byte> currentBytes = new ArrayList<>();

            for (int addr : addresses) {
                byte val = memory.get(addr);
                if (currentBytes.size() == 8 || addr != currentStartAddr + currentBytes.size()) {
                    rows.add(formatHexRow(currentStartAddr, currentBytes));
                    currentStartAddr = addr;
                    currentBytes.clear();
                }
                currentBytes.add(val);
            }
            if (!currentBytes.isEmpty()) {
                rows.add(formatHexRow(currentStartAddr, currentBytes));
            }
        }

        listView.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return rows.size(); }
            @Override public Object getItem(int position) { return rows.get(position); }
            @Override public long getItemId(int position) { return position; }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                if (convertView == null) {
                    convertView = getLayoutInflater().inflate(R.layout.item_hex_row, parent, false);
                }
                String[] data = rows.get(position);
                ((TextView) convertView.findViewById(R.id.tv_addr)).setText(data[0]);
                ((TextView) convertView.findViewById(R.id.tv_hex)).setText(data[1]);
                ((TextView) convertView.findViewById(R.id.tv_ansi)).setText(data[2]);
                return convertView;
            }
        });

        popupView.findViewById(R.id.btn_close_popup).setOnClickListener(v -> popupWindow.dismiss());
        popupWindow.showAtLocation(binding.getRoot(), Gravity.CENTER, 0, 0);
    }

    private String[] formatHexRow(int startAddr, List<Byte> bytes) {
        StringBuilder hexStr = new StringBuilder();
        StringBuilder ansi = new StringBuilder();

        for (byte b : bytes) {
            hexStr.append(String.format(Locale.US, "%02X ", b));
            ansi.append((b >= 32 && b <= 126) ? (char) b : '.');
        }

        while (hexStr.length() < 24) {
            hexStr.append("   ");
        }

        return new String[] { String.format(Locale.US, "%04X:", startAddr), hexStr.toString().trim(), ansi.toString() };
    }

    private void exportFiles() {
        saveActiveEditorContent();
        Uri uri = getSavedExportUri();
        if (uri == null || !hasPersistedPermission(uri)) {
            launchFolderPicker(false);
        } else {
            exportToSelectedFolder(uri);
        }
    }

    private void launchFolderPicker(boolean forceChange) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        intent.putExtra("android.provider.extra.SHOW_ADVANCED", true);

        if (forceChange) {
            clearSavedExportUri();
        }

        Uri initialUri = resolveInitialFolderUri();
        if (initialUri != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri);
        }

        folderPickerLauncher.launch(intent);
    }

    private Uri resolveInitialFolderUri() {
        Uri saved = getSavedExportUri();
        if (saved != null) {
            return saved;
        }

        try {
            return DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "primary:Download");
        } catch (Exception ignore) {
            return null;
        }
    }

    private void exportToSelectedFolder(Uri treeUri) {
        String projectName = activeProjectName();
        // Nota: Ya no forzamos rename aquí, confiamos en la sincronización en tiempo real.
        
        refreshTabs();
        loadActiveFileInEditor();

        File projectDir = activeProjectDir();
        persistCurrentModuleSources(projectDir);

        executeAsync(() -> {
            List<File> filesToExport = collectProjectFilesForExport(projectDir, projectName);
            if (filesToExport.isEmpty()) {
                log(getString(R.string.log_no_files_to_export));
                return;
            }

            int count = 0;
            for (File file : filesToExport) {
                String exportName = file.getName();
                if (saveFileToDocumentTree(treeUri, exportName, file)) {
                    count++;
                }
            }

            int finalCount = count;
            log(finalCount > 0
                    ? getString(R.string.log_export_success, finalCount)
                    : getString(R.string.log_export_failed));
        });
    }

    private List<File> collectProjectFilesForExport(File projectDir, String projectName) {
        List<File> files = new ArrayList<>();
        ModuleState state = getCurrentState();

        // 1. Exportar fuentes actuales (ya tienen los nombres correctos)
        for (String sourceName : state.files.keySet()) {
            File source = new File(projectDir, sourceName);
            if (source.exists() && source.isFile()) {
                files.add(source);
            }
        }

        // 2. Exportar artefactos generados (hex, lst, etc.) que coincidan con el nombre del proyecto
        // o con los archivos fuente
        File[] projectEntries = projectDir.listFiles();
        if (projectEntries != null) {
            for (File file : projectEntries) {
                if (!file.isFile()) continue;
                String name = file.getName();
                
                // Si el archivo ya fue añadido (es fuente), saltar
                boolean alreadyAdded = false;
                for (File existing : files) {
                    if (existing.getName().equals(name)) {
                        alreadyAdded = true;
                        break;
                    }
                }
                if (alreadyAdded) continue;

                // Criterio de inclusión para artefactos:
                // Coincide con nombre del proyecto O coincide con nombre de algún archivo fuente (sin ext)
                if (name.startsWith(projectName + ".")) {
                    files.add(file);
                    continue;
                }
                
                // Chequear si corresponde a un fuente secundario (ej: utils.asm -> utils.o)
                for (String sourceName : state.files.keySet()) {
                    String base = getBaseName(sourceName);
                    if (name.startsWith(base + ".")) {
                        files.add(file);
                        break;
                    }
                }
            }
        }

        return files;
    }

    private boolean saveFileToDocumentTree(Uri treeUri, String displayName, File sourceFile) {
        try {
            DocumentFile root = DocumentFile.fromTreeUri(this, treeUri);
            if (root == null) return false;

            DocumentFile file = root.findFile(displayName);
            if (file == null) {
                file = root.createFile(getMimeType(displayName), displayName);
            }
            if (file == null) return false;

            try (InputStream in = new FileInputStream(sourceFile);
                 OutputStream out = getContentResolver().openOutputStream(file.getUri(), "w")) {
                if (out == null) return false;
                byte[] buffer = new byte[8192];
                int len;
                while ((len = in.read(buffer)) > 0) {
                    out.write(buffer, 0, len);
                }
                return true;
            }
        } catch (SecurityException sec) {
            Log.e(TAG, "Permiso SAF perdido", sec);
            clearSavedExportUri();
            log(getString(R.string.log_saf_permission_lost));
            postToUi(() -> launchFolderPicker(false));
            return false;
        } catch (Exception e) {
            Log.e(TAG, "Error guardando archivo", e);
            return false;
        }
    }

    private String getMimeType(String fileName) {
        return "application/octet-stream";
    }

    private void persistCurrentModuleSources(File projectDir) {
        if (!projectDir.exists() && !projectDir.mkdirs()) {
            log(getString(R.string.log_cant_prep_export_dir));
            return;
        }

        ModuleState state = getCurrentState();
        LinkedHashMap<String, String> snapshotFiles = new LinkedHashMap<>(state.files);
        for (String fileName : snapshotFiles.keySet()) {
            boolean saved = FileManager.writeToFile(new File(projectDir, fileName), snapshotFiles.get(fileName));
            if (!saved) {
                log(getString(R.string.log_cant_save_source_export, fileName));
            }
        }
    }

    private void saveExportUri(Uri uri) {
        try {
            Uri previous = getSavedExportUri();
            if (previous != null && !previous.equals(uri)) {
                try {
                    getContentResolver().releasePersistableUriPermission(previous,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                } catch (Exception ignored) {
                }
            }

            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    .edit()
                    .putString(KEY_EXPORT_URI, uri.toString())
                    .apply();
        } catch (SecurityException sec) {
            Log.e(TAG, "No se pudo persistir permiso SAF", sec);
            log(getString(R.string.log_cant_save_saf_permission));
        }
    }

    private Uri getSavedExportUri() {
        String uri = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(KEY_EXPORT_URI, null);
        return uri == null ? null : Uri.parse(uri);
    }

    private boolean hasPersistedPermission(Uri uri) {
        for (android.content.UriPermission permission : getContentResolver().getPersistedUriPermissions()) {
            if (permission.getUri().equals(uri) && permission.isWritePermission()) {
                return true;
            }
        }
        return false;
    }

    private void clearSavedExportUri() {
        Uri previous = getSavedExportUri();
        if (previous != null) {
            try {
                getContentResolver().releasePersistableUriPermission(previous,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {
            }
        }

        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .remove(KEY_EXPORT_URI)
                .apply();
    }

    private boolean isScrollAtBottom() {
        if (binding.scrollLogs == null || binding.textLogs == null) return true;
        int scrollY = binding.scrollLogs.getScrollY();
        int scrollHeight = binding.scrollLogs.getHeight();
        int contentHeight = binding.textLogs.getHeight();
        if (contentHeight == 0) return true;
        return (scrollY + scrollHeight) >= (contentHeight - 100);
    }

    private final Runnable logUpdater = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) {
                isLogUpdatePending = false;
                return;
            }
            String fullLogs;
            synchronized (consoleLines) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < consoleLines.size(); i++) {
                    if (i > 0) {
                        sb.append("\n");
                    }
                    sb.append(consoleLines.get(i).toString());
                }
                fullLogs = sb.toString();
                isLogUpdatePending = false;
            }

            final boolean wasAtBottom = isScrollAtBottom();
            final int scrollY = binding.scrollLogs.getScrollY();

            binding.textLogs.setText(fullLogs);

            boolean shouldScrollToBottom = wasAtBottom || isCompiling;

            if (shouldScrollToBottom) {
                binding.scrollLogs.post(() -> binding.scrollLogs.fullScroll(View.FOCUS_DOWN));
            } else {
                binding.scrollLogs.post(() -> binding.scrollLogs.setScrollY(scrollY));
            }
        }
    };

    public void log(String message) {
        appendCapturedBuildLog(message + "\n");
        if (Looper.myLooper() == Looper.getMainLooper()) {
            appendLogOnUi(message);
        } else {
            runOnUiThread(() -> appendLogOnUi(message));
        }
    }

    public void logRaw(String chunk) {
        appendCapturedBuildLog(chunk);
        if (Looper.myLooper() == Looper.getMainLooper()) {
            appendRawLogOnUi(chunk);
        } else {
            runOnUiThread(() -> appendRawLogOnUi(chunk));
        }
    }

    private void appendLogOnUi(String message) {
        appendRawLogOnUi(message + "\n");
    }

    private void appendRawLogOnUi(String text) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        synchronized (consoleLines) {
            if (consoleLines.isEmpty()) {
                consoleLines.add(new StringBuilder());
                currentLineIndex = 0;
            }

            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '\n') {
                    consoleLines.add(new StringBuilder());
                    currentLineIndex = consoleLines.size() - 1;
                    cursorAtStartOfLine = false;
                } else if (c == '\r') {
                    cursorAtStartOfLine = true;
                } else if (c == '\b') {
                    StringBuilder currentLine = consoleLines.get(currentLineIndex);
                    if (currentLine.length() > 0) {
                        currentLine.setLength(currentLine.length() - 1);
                    }
                } else {
                    StringBuilder currentLine = consoleLines.get(currentLineIndex);
                    if (cursorAtStartOfLine) {
                        currentLine.setLength(0);
                        cursorAtStartOfLine = false;
                    }
                    currentLine.append(c);
                }
            }

            while (consoleLines.size() > 1000) {
                consoleLines.remove(0);
                currentLineIndex--;
            }
            if (currentLineIndex < 0) {
                currentLineIndex = 0;
            }
        }

        if (!isLogUpdatePending) {
            isLogUpdatePending = true;
            logHandler.postDelayed(logUpdater, 80);
        }
    }

    public void clearTerminal() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        deleteTerminalCache();
        synchronized (consoleLines) {
            consoleLines.clear();
            currentLineIndex = -1;
            cursorAtStartOfLine = false;
        }
        binding.textLogs.setText("");
        log(getString(R.string.terminal_reset));
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        synchronized (consoleLines) {
            if (!consoleLines.isEmpty()) {
                saveTerminalCache();
                outState.putBoolean(KEY_HAS_TERMINAL_CACHE, true);
            }
        }
    }

    private void saveTerminalCache() {
        File cacheFile = new File(getCacheDir(), TERMINAL_CACHE_FILE);
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(cacheFile), StandardCharsets.UTF_8))) {
            synchronized (consoleLines) {
                for (int i = 0; i < consoleLines.size(); i++) {
                    writer.write(consoleLines.get(i).toString());
                    writer.newLine();
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error guardando cache de terminal", e);
        }
    }

    private boolean restoreTerminalCache() {
        File cacheFile = new File(getCacheDir(), TERMINAL_CACHE_FILE);
        if (!cacheFile.exists() || cacheFile.length() == 0) {
            return false;
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(cacheFile), StandardCharsets.UTF_8))) {
            StringBuilder fullText = new StringBuilder();
            synchronized (consoleLines) {
                consoleLines.clear();
                String line;
                boolean first = true;
                while ((line = reader.readLine()) != null) {
                    consoleLines.add(new StringBuilder(line));
                    if (!first) {
                        fullText.append("\n");
                    }
                    fullText.append(line);
                    first = false;
                }
                currentLineIndex = Math.max(0, consoleLines.size() - 1);
                cursorAtStartOfLine = false;
            }
            binding.textLogs.setText(fullText.toString());
            binding.scrollLogs.post(() -> binding.scrollLogs.fullScroll(View.FOCUS_DOWN));
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Error restaurando cache de terminal", e);
            return false;
        } finally {
            // Se limpia inmediatamente el archivo temporal tras cargarlo en memoria
            deleteTerminalCache();
        }
    }

    private void deleteTerminalCache() {
        File cacheFile = new File(getCacheDir(), TERMINAL_CACHE_FILE);
        if (cacheFile.exists()) {
            cacheFile.delete();
        }
    }

    public void toggleTerminalSize() {
        if (isTerminalMinimized) {
            toggleTerminalMinimize();
        }
        isTerminalExpanded = !isTerminalExpanded;
        if (isTerminalExpanded) {
            binding.cardEditor.setVisibility(View.GONE);
            if (binding.cardPicSelector != null) {
                binding.cardPicSelector.setVisibility(View.GONE);
            }
            if (binding.btnToggleTerminalSize != null) {
                binding.btnToggleTerminalSize.setText(R.string.btn_restore_terminal);
            }
            if (binding.btnMinimizeTerminal != null) {
                binding.btnMinimizeTerminal.setVisibility(View.GONE);
            }
        } else {
            binding.cardEditor.setVisibility(View.VISIBLE);
            if (binding.cardPicSelector != null) {
                binding.cardPicSelector.setVisibility(View.VISIBLE);
            }
            if (binding.btnToggleTerminalSize != null) {
                binding.btnToggleTerminalSize.setText(R.string.btn_expand_terminal);
            }
            if (binding.btnMinimizeTerminal != null) {
                binding.btnMinimizeTerminal.setVisibility(View.VISIBLE);
            }
        }
    }

    public void toggleTerminalMinimize() {
        if (isTerminalExpanded) {
            isTerminalExpanded = false;
            binding.cardEditor.setVisibility(View.VISIBLE);
            if (binding.cardPicSelector != null) {
                binding.cardPicSelector.setVisibility(View.VISIBLE);
            }
            if (binding.btnToggleTerminalSize != null) {
                binding.btnToggleTerminalSize.setText(R.string.btn_expand_terminal);
            }
            if (binding.btnMinimizeTerminal != null) {
                binding.btnMinimizeTerminal.setVisibility(View.VISIBLE);
            }
        }

        isTerminalMinimized = !isTerminalMinimized;
        androidx.constraintlayout.widget.ConstraintLayout.LayoutParams lpLogs =
                (androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) binding.cardLogs.getLayoutParams();
        androidx.constraintlayout.widget.ConstraintLayout.LayoutParams lpEditor =
                (androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) binding.cardEditor.getLayoutParams();

        if (isTerminalMinimized) {
            binding.scrollLogs.setVisibility(View.GONE);
            if (binding.panelAgentChat != null) binding.panelAgentChat.setVisibility(View.GONE);
            if (binding.btnClearLogs != null) binding.btnClearLogs.setVisibility(View.GONE);
            if (binding.btnToggleTerminalSize != null) binding.btnToggleTerminalSize.setVisibility(View.GONE);
            if (binding.btnMinimizeTerminal != null) {
                binding.btnMinimizeTerminal.setText(R.string.btn_restore_minimize_terminal);
            }
            lpLogs.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            lpLogs.verticalWeight = 0f;
            lpEditor.verticalWeight = 1.0f;
        } else {
            binding.scrollLogs.setVisibility(isAgentChatTabActive ? View.GONE : View.VISIBLE);
            if (binding.panelAgentChat != null) {
                binding.panelAgentChat.setVisibility(isAgentChatTabActive ? View.VISIBLE : View.GONE);
            }
            if (binding.btnClearLogs != null) binding.btnClearLogs.setVisibility(View.VISIBLE);
            if (binding.btnToggleTerminalSize != null) binding.btnToggleTerminalSize.setVisibility(View.VISIBLE);
            if (binding.btnMinimizeTerminal != null) {
                binding.btnMinimizeTerminal.setText(R.string.btn_minimize_terminal);
            }
            lpLogs.height = 0;
            lpLogs.verticalWeight = 1.2f;
            lpEditor.verticalWeight = 2.3f;
        }
        binding.cardLogs.setLayoutParams(lpLogs);
        binding.cardEditor.setLayoutParams(lpEditor);
    }

    private void setAgentChatTabActive(boolean active) {
        isAgentChatTabActive = active;
        if (isTerminalMinimized) {
            toggleTerminalMinimize();
        }
        if (binding.scrollLogs != null) {
            binding.scrollLogs.setVisibility(active ? View.GONE : View.VISIBLE);
        }
        if (binding.panelAgentChat != null) {
            binding.panelAgentChat.setVisibility(active ? View.VISIBLE : View.GONE);
        }
        if (binding.textTerminalTitle != null) {
            binding.textTerminalTitle.setTextColor(active ? 0xFF8B949E : 0xFF80CBC4);
        }
        if (binding.btnTabAgentChat != null) {
            binding.btnTabAgentChat.setTextColor(active ? 0xFF80CBC4 : 0xFF8B949E);
        }
        if (active) {
            refreshInlineAgentUi();
        }
    }

    private void refreshInlineAgentUi() {
        if (binding == null) {
            return;
        }
        updateInlineAgentStatus(RemoteAgentRuntime.get().lastStatus());
        inlineAgentBusy = RemoteAgentRuntime.get().isAgentBusy();
        if (binding.textInlineTranscript != null) {
            renderInlineTranscript(RemoteAgentRuntime.get().transcript());
        }
        updateAgentTabLabel();
        updateEditorRemoteBadge();
    }

    private void clearInlineAgentLog() {
        RemoteAgentRuntime.get().clearTranscript();
        if (binding != null && binding.textInlineTranscript != null) {
            binding.textInlineTranscript.setText("");
            AgentDialogHelper.resetState(binding.textInlineTranscript);
        }
        resetInlineThought();
    }

    /**
     * Vuelca la transcripción separando el pensamiento del agente: los turnos
     * anteriores dejan solo una línea de resumen y el turno actual se muestra
     * en el bloque colapsable.
     */
    private void renderInlineTranscript(
            List<RemoteAgentController.TranscriptEvent> events) {
        if (binding == null || binding.textInlineTranscript == null || events == null) {
            return;
        }
        int lastUser = -1;
        for (int i = 0; i < events.size(); i++) {
            if (events.get(i).kind == RemoteAgentController.TranscriptKind.USER) {
                lastUser = i;
            }
        }
        mainHandler.removeCallbacks(inlineThoughtUiTask);
        inlineThoughtUiPending = false;
        binding.textInlineTranscript.setText("");
        AgentDialogHelper.resetState(binding.textInlineTranscript);
        inlineThoughtBuffer.setLength(0);
        inlineThoughtFinished = false;
        boolean thoughtActiveInCurrentTurn = false;
        for (int i = 0; i < events.size(); i++) {
            RemoteAgentController.TranscriptEvent event = events.get(i);
            if (event.kind == RemoteAgentController.TranscriptKind.THOUGHT) {
                if (i <= lastUser) {
                    String preview = thoughtPreview(event.text, 100);
                    if (!preview.isEmpty()) {
                        AgentDialogHelper.appendColoredLine(
                                binding.textInlineTranscript,
                                binding.scrollInlineTranscript,
                                "… " + preview, 0xFF9E9E9E);
                    }
                } else {
                    if (!thoughtActiveInCurrentTurn && inlineThoughtBuffer.length() > 0) {
                        inlineThoughtBuffer.setLength(0);
                    }
                    appendThoughtChunk(event.text);
                    thoughtActiveInCurrentTurn = true;
                }
                continue;
            }
            if (i > lastUser && (event.kind == RemoteAgentController.TranscriptKind.AGENT
                    || event.kind == RemoteAgentController.TranscriptKind.TOOL
                    || (event.kind == RemoteAgentController.TranscriptKind.SYSTEM
                    && event.text != null
                    && event.text.startsWith("Turno terminado")))) {
                thoughtActiveInCurrentTurn = false;
            }
            AgentDialogHelper.appendTranscriptEvent(
                    binding.textInlineTranscript, binding.scrollInlineTranscript, event);
        }
        inlineThoughtExpanded = false;
        if (inlineThoughtBuffer.length() > 0
                && (!thoughtActiveInCurrentTurn
                || RemoteAgentRuntime.get().lastAgentState() != AcpClient.State.BUSY)) {
            inlineThoughtFinished = true;
        }
        updateInlineThoughtUi();
    }

    private void appendInlineThought(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        if (inlineThoughtFinished) {
            // Nuevo turno con pensamiento: el bloque deja de mostrar el
            // resumen anterior y empieza a recoger el actual.
            inlineThoughtBuffer.setLength(0);
            inlineThoughtFinished = false;
            inlineThoughtExpanded = false;
        }
        appendThoughtChunk(text);
        if (inlineThoughtBuffer.length() > 0) {
            scheduleInlineThoughtUi();
        }
    }

    /**
     * El pensamiento llega en fragmentos muy seguidos; reconstruir el TextView
     * en cada uno bloquearía el hilo principal. Se agrupan en ~8 fps.
     */
    private void scheduleInlineThoughtUi() {
        if (inlineThoughtUiPending) {
            return;
        }
        inlineThoughtUiPending = true;
        mainHandler.postDelayed(inlineThoughtUiTask, 120L);
    }

    private void appendThoughtChunk(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        String chunk = text;
        if (inlineThoughtBuffer.length() == 0) {
            int start = 0;
            while (start < chunk.length() && Character.isWhitespace(chunk.charAt(start))) {
                start++;
            }
            chunk = chunk.substring(start);
            if (chunk.isEmpty()) {
                return;
            }
        }
        inlineThoughtBuffer.append(chunk);
        if (inlineThoughtBuffer.length() > MAX_INLINE_THOUGHT_CHARS) {
            int cut = inlineThoughtBuffer.length() - MAX_INLINE_THOUGHT_CHARS;
            int newline = inlineThoughtBuffer.indexOf("\n", cut);
            inlineThoughtBuffer.delete(0, newline >= 0 && newline - cut < 400
                    ? newline + 1 : cut);
        }
    }

    private void finishInlineThoughtTurn() {
        mainHandler.removeCallbacks(inlineThoughtUiTask);
        inlineThoughtUiPending = false;
        if (inlineThoughtBuffer.length() == 0) {
            return;
        }
        inlineThoughtFinished = true;
        inlineThoughtExpanded = false;
        updateInlineThoughtUi();
    }

    /**
     * Convierte el pensamiento del turno que acaba de cerrarse en una línea de
     * la transcripción. Así el bloque colapsable solo muestra el turno actual,
     * igual que en OpenCode.
     */
    private void summarizeInlineThoughtIntoTurn() {
        if (inlineThoughtBuffer.length() == 0) {
            resetInlineThought();
            return;
        }
        String preview = thoughtPreview(inlineThoughtBuffer.toString(), 100);
        if (!preview.isEmpty() && binding != null && binding.textInlineTranscript != null) {
            AgentDialogHelper.appendColoredLine(
                    binding.textInlineTranscript,
                    binding.scrollInlineTranscript,
                    "… " + preview,
                    0xFF9E9E9E);
        }
        resetInlineThought();
    }

    private void resetInlineThought() {
        mainHandler.removeCallbacks(inlineThoughtUiTask);
        inlineThoughtUiPending = false;
        inlineThoughtBuffer.setLength(0);
        inlineThoughtFinished = false;
        inlineThoughtExpanded = false;
        updateInlineThoughtUi();
    }

    private void updateInlineThoughtUi() {
        if (binding == null || binding.groupInlineThought == null) {
            return;
        }
        boolean hasThought = inlineThoughtBuffer.length() > 0;
        binding.groupInlineThought.setVisibility(hasThought ? View.VISIBLE : View.GONE);
        if (!hasThought) {
            if (binding.textInlineThought != null) {
                binding.textInlineThought.setText("");
            }
            return;
        }
        if (binding.textInlineThought != null) {
            if (inlineThoughtExpanded) {
                // Mientras el agente escribe el bloque crece muy rápido: se
                // muestra la cola y no las 48 KB completas en cada refresco.
                binding.textInlineThought.setText(
                        thoughtTail(inlineThoughtBuffer, MAX_INLINE_THOUGHT_VIEW_CHARS));
            } else {
                binding.textInlineThought.setText("");
            }
        }
        if (binding.textInlineThoughtPreview != null) {
            binding.textInlineThoughtPreview.setText(thoughtPreview(inlineThoughtBuffer.toString(), 90));
            binding.textInlineThoughtPreview.setVisibility(
                    inlineThoughtExpanded ? View.GONE : View.VISIBLE);
        }
        if (binding.textInlineThoughtToggle != null) {
            binding.textInlineThoughtToggle.setText(inlineThoughtExpanded ? "▾" : "▸");
        }
        if (binding.textInlineThoughtTitle != null) {
            binding.textInlineThoughtTitle.setText(inlineThoughtFinished
                    ? R.string.inline_agent_thought_done
                    : R.string.inline_agent_thinking);
            binding.textInlineThoughtTitle.setTextColor(
                    inlineThoughtFinished ? 0xFF80CBC4 : 0xFFFFCB6B);
        }
        if (binding.scrollInlineThought != null) {
            binding.scrollInlineThought.setVisibility(
                    inlineThoughtExpanded ? View.VISIBLE : View.GONE);
            if (inlineThoughtExpanded) {
                binding.scrollInlineThought.post(
                        () -> binding.scrollInlineThought.fullScroll(View.FOCUS_DOWN));
            }
        }
    }

    /** Cola del pensamiento para no maquetar decenas de miles de caracteres. */
    private static String thoughtTail(CharSequence text, int maxChars) {
        if (text == null) {
            return "";
        }
        int length = text.length();
        if (length <= maxChars) {
            return text.toString();
        }
        int start = length - maxChars;
        int newline = text.toString().indexOf('\n', start);
        if (newline >= 0 && newline - start < 400) {
            start = newline + 1;
        }
        return "…\n" + text.subSequence(start, length);
    }

    /** Primera línea útil del pensamiento, recortada para el encabezado. */
    private static String thoughtPreview(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        String value = text.trim();
        if (value.isEmpty()) {
            return "";
        }
        int newline = value.indexOf('\n');
        if (newline >= 0) {
            value = value.substring(0, newline);
        }
        value = value.replaceAll("\\s+", " ").trim();
        if (value.length() > maxChars) {
            value = value.substring(0, Math.max(0, maxChars - 1)).trim() + "…";
        }
        return value;
    }

    private void updateAgentTabLabel() {
        if (binding == null || binding.btnTabAgentChat == null) {
            return;
        }
        // La pestaña conserva siempre su nombre; el estado de trabajo se
        // muestra dentro del panel, sin un punto de actividad.
        binding.btnTabAgentChat.setText(R.string.inline_agent_tab);
    }

    private void updateInlineAgentStatus(String status) {
        if (binding == null || binding.textInlineAgentStatus == null) {
            return;
        }
        boolean connected = RemoteAgentRuntime.get().isConnected();
        boolean busy = inlineAgentBusy || RemoteAgentRuntime.get().isAgentBusy();
        String workingLabel = getString(R.string.inline_agent_working);
        boolean statusLooksWorking = status != null && (status.equalsIgnoreCase(workingLabel)
                || status.toLowerCase(Locale.US).startsWith("trabajando")
                || status.toLowerCase(Locale.US).startsWith("working"));
        String topStatus;
        if (status == null || status.isEmpty() || statusLooksWorking) {
            topStatus = connected
                    ? getString(R.string.remote_agent_connected)
                    : getString(R.string.remote_status_disconnected);
        } else {
            topStatus = status;
        }
        binding.textInlineAgentStatus.setText(topStatus);

        if (binding.layoutInlineAgentWorking != null) {
            binding.layoutInlineAgentWorking.setVisibility(busy ? View.VISIBLE : View.GONE);
        }
        if (binding.textInlineAgentWorking != null) {
            binding.textInlineAgentWorking.setText(R.string.inline_agent_working);
        }
        if (binding.btnInlineAgentConnect != null) {
            binding.btnInlineAgentConnect.setText(
                    connected ? R.string.remote_disconnect : R.string.remote_connect);
        }
        // El botón Enviar permanece siempre visible; si no hay conexión,
        // sendInlineAgentPrompt() muestra el aviso correspondiente.
    }

    private void updateEditorRemoteBadge() {
        if (binding == null || binding.textEditorRemoteBadge == null) {
            return;
        }
        String linkedPath = RemoteAgentRuntime.get().editor().openPath();
        if (RemoteAgentRuntime.get().isConnected() && linkedPath != null && !linkedPath.isEmpty()) {
            binding.textEditorRemoteBadge.setText(getString(R.string.editor_remote_linked_badge, linkedPath));
            binding.textEditorRemoteBadge.setVisibility(View.VISIBLE);
        } else {
            binding.textEditorRemoteBadge.setVisibility(View.GONE);
        }
    }

    private void handleInlineAgentConnectClick() {
        if (RemoteAgentRuntime.get().isConnected()) {
            proExpiryDisconnectPending = false;
            RemoteAgentRuntime.get().disconnect(this);
            updateInlineAgentStatus(getString(R.string.remote_status_disconnected));
            updateEditorRemoteBadge();
            updateAgentTabLabel();
            return;
        }
        if (!isProActive()) {
            requestProThen(this::openAgentSettings);
            return;
        }
        openAgentSettings();
    }

    private void openAgentSettings() {
        startActivity(new Intent(this, RemoteAgentActivity.class));
    }

    private void sendInlineAgentPrompt() {
        if (!isProActive()) {
            requestProThen(this::sendInlineAgentPrompt);
            return;
        }
        if (!RemoteAgentRuntime.get().isConnected()) {
            Toast.makeText(this, getString(R.string.inline_agent_connect_first), Toast.LENGTH_SHORT).show();
            return;
        }
        String text = binding.editInlinePrompt.getText() == null
                ? ""
                : binding.editInlinePrompt.getText().toString().trim();
        if (text.isEmpty()) {
            return;
        }
        binding.editInlinePrompt.setText("");
        RemoteAgentRuntime.get().prompt(text);
    }

    private void updateLogs(String text) {
        log(text);
    }

    static {
        try {
            System.loadLibrary("ptc");
        } catch (UnsatisfiedLinkError ignored) {
            // Ignored in local JVM unit testing environments
        }
    }

    public native String stringFromJNI();

    // ═══════════════════════════════════════════════════════════════════
    //  Pro: compra de por vida y pase de 15 minutos
    // ═══════════════════════════════════════════════════════════════════

    private boolean isProLifetime() {
        return BillingManager.isAdsRemoved(this);
    }

    private boolean isProActive() {
        return isProLifetime() || ProPassManager.hasActivePass(this);
    }

    private void onProPassStateChanged() {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            refreshProUi();
            syncAdsWithProState();
            maybeDisconnectExpiredProPass();
        });
    }

    /**
     * Desconecta el agente cuando el pase Pro temporal ya expiró. Si el agente
     * está resolviendo un turno se espera a que termine: cortar SSH a mitad de
     * una tarea dejaría el proyecto a medias.
     */
    private void maybeDisconnectExpiredProPass() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (proPassManager == null && !isProLifetime()) {
            return;
        }
        boolean stillPro = isProLifetime()
                || (proPassManager != null && proPassManager.hasActivePass());
        if (stillPro || !RemoteAgentRuntime.get().isConnected()) {
            proExpiryDisconnectPending = false;
            updateAgentTabLabel();
            return;
        }
        if (RemoteAgentRuntime.get().isAgentBusy()) {
            if (!proExpiryDisconnectPending) {
                proExpiryDisconnectPending = true;
                Toast.makeText(this, R.string.pro_pass_expired_waiting_agent,
                        Toast.LENGTH_LONG).show();
            }
            updateAgentTabLabel();
            return;
        }
        proExpiryDisconnectPending = false;
        RemoteAgentRuntime.get().disconnect(this);
        updateInlineAgentStatus(getString(R.string.remote_status_disconnected));
        updateEditorRemoteBadge();
        updateAgentTabLabel();
        Toast.makeText(this, R.string.pro_pass_expired, Toast.LENGTH_SHORT).show();
    }

    /** Actualiza el título del toolbar, el botón Pro y el contador. */
    private void refreshProUi() {
        if (binding == null) {
            return;
        }
        mainHandler.removeCallbacks(proPassTicker);
        updateProTitle();
        if (!isProLifetime() && proPassManager != null && proPassManager.hasActivePass()) {
            mainHandler.postDelayed(proPassTicker, 1000L);
        }
        invalidateOptionsMenu();
    }

    /**
     * El título del toolbar siempre muestra el nombre de la app. El estado Pro
     * y el contador viven en el menú superior derecho.
     */
    private void updateProTitle() {
        if (binding == null || binding.toolbar == null) {
            return;
        }
        binding.toolbar.setSubtitle(null);
        if (!TextUtils.equals(binding.toolbar.getTitle(), getString(R.string.app_name))) {
            binding.toolbar.setTitle(R.string.app_name);
        }
    }

    /** Oculta o restaura los anuncios cuando cambia el estado Pro. */
    private void syncAdsWithProState() {
        boolean active = isProActive();
        if (lastProActive == null) {
            lastProActive = active;
            if (active) {
                hideAdsForPro();
            }
            return;
        }
        if (active == lastProActive) {
            return;
        }
        lastProActive = active;
        if (active) {
            hideAdsForPro();
            return;
        }
        adsRequested = false;
        if (ConsentManager.canRequestAds()) {
            applyConsentState(true);
        }
    }

    private void hideAdsForPro() {
        if (binding == null) {
            return;
        }
        binding.bannerContainer.setVisibility(View.GONE);
        mBannerLoaded = false;
        if (mBannerAdView != null) {
            mBannerAdView.pause();
            mBannerAdView.setVisibility(View.GONE);
        }
        destroyNativeAd();
        mInterstitialAd = null;
        mInterstitialLoadedAt = 0;
    }

    private void showProDialog() {
        pendingProAction = null;
        showProDialogInternal();
    }

    private void showProDialogInternal() {
        if (isProLifetime()) {
            ProAccessDialog.showLifetimeStatus(this);
            return;
        }
        ProAccessDialog.show(this, billingManager, proPassManager,
                rewardedAdManager, this::onProUnlocked);
    }

    /** Ejecuta una acción reservada a Pro, pidiendo el pase o la compra si hace falta. */
    private void requestProThen(Runnable action) {
        if (isProActive()) {
            action.run();
            return;
        }
        pendingProAction = action;
        showProDialogInternal();
    }

    private void onProUnlocked() {
        lastProActive = true;
        hideAdsForPro();
        refreshProUi();
        Runnable action = pendingProAction;
        pendingProAction = null;
        if (action != null) {
            action.run();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        RemoteAgentRuntime.get().addListener(inlineAgentListener);
        refreshInlineAgentUi();
    }

    @Override
    protected void onPause() {
        activityResumed = false;
        commitProjectNameEdit();
        cancelProjectAutosave();
        persistActiveProject();
        RemoteAgentRuntime.get().unbindEditor();
        mainHandler.removeCallbacks(proPassTicker);
        if (mBannerAdView != null) {
            mBannerAdView.pause();
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityResumed = true;
        if (mBannerAdView != null) {
            mBannerAdView.resume();
        }
        refreshProUi();
        syncAdsWithProState();
        maybeDisconnectExpiredProPass();
        RemoteAgentRuntime.get().flushPendingProjectSync();
        if (pendingRemoteTabsRefresh || pendingRemoteActiveContent) {
            scheduleRemoteUiRefresh();
        }
        if (binding != null) {
            RemoteAgentRuntime.get().bindEditor(binding.editAsm, getCurrentState().activeFile);
            if (RemoteAgentRuntime.get().consumeOpenInlineAgentPanel()) {
                setAgentChatTabActive(true);
            } else {
                refreshInlineAgentUi();
            }
        }
    }

    @Override
    protected void onDestroy() {
        RemoteAgentRuntime.get().unbindProjectBridge(remoteProjectBridge);
        // No dejar una vista enfocada al desacoplar la jerarquía: ViewRootImpl
        // puede lanzar NPE en fireAccessibilityFocusEventIfHasFocusedNode.
        if (binding != null) {
            clearFocusAndAccessibility(binding.getRoot());
        }

        mainHandler.removeCallbacksAndMessages(null);
        logHandler.removeCallbacksAndMessages(null);
        mainHandler.removeCallbacks(proPassTicker);

        if (isFinishing()) {
            executor.shutdownNow();
            deleteTerminalCache();
        } else {
            // Rotación/recreación: dejar terminar el trabajo en curso. Los hilos
            // son daemon y ya no publican en la actividad destruida.
            executor.shutdown();
        }

        if (billingManager != null) {
            billingManager.destroy();
        }
        if (rewardedAdManager != null) {
            rewardedAdManager.destroy();
        }
        destroyNativeAd();
        if (mBannerAdView != null) {
            mBannerAdView.destroy();
            mBannerAdView = null;
            mBannerWidthDp = -1;
        }

        super.onDestroy();
    }
}