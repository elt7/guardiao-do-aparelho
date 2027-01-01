package com.diego.guardiaoaparelho;

import android.app.Activity;
import android.app.AppOpsManager;
import android.app.KeyguardManager;
import android.app.admin.DevicePolicyManager;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.content.pm.ActivityInfo;
import android.content.pm.ProviderInfo;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.net.NetworkInterface;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.CancellationException;

/**
 * Guardião do Aparelho — auditor de privacidade 100% offline.
 *
 * Sem permissão de INTERNET de propósito: nada sai do aparelho.
 * Única permissão: QUERY_ALL_PACKAGES (normal, sem aviso), só para enxergar
 * a lista completa de apps instalados no Android 11+.
 * Tudo que é mostrado é lido de verdade do sistema; o que não dá para
 * medir aparece como "Sem nota", nunca inventado.
 */
public class MainActivity extends Activity {
    static final int BG = 0xFF0B1220, CARD = 0xFF16213A, TXT = 0xFFF1F5F9,
            MUT = 0xFF94A3B8, ACC = 0xFF4ADE80, WARN = 0xFFFACC15,
            BAD = 0xFFF87171, BLUE = 0xFF38BDF8, CARD2 = 0xFF1E2C4A, LINE = 0xFF24365C;
    // v4.2.1: única fonte da versão (cabeçalho, UI e apêndice); o manifesto usa o mesmo versionName.
    static final String VERSION = "4.2.3";

    // Grupos de permissões sensíveis: rótulo -> permissões Android
    static final LinkedHashMap<String, String[]> GROUPS = new LinkedHashMap<>();
    static {
        GROUPS.put("📷 Câmera", new String[]{"android.permission.CAMERA"});
        GROUPS.put("🎙️ Microfone", new String[]{"android.permission.RECORD_AUDIO"});
        GROUPS.put("📍 Localização", new String[]{
                "android.permission.ACCESS_FINE_LOCATION",
                "android.permission.ACCESS_COARSE_LOCATION",
                "android.permission.ACCESS_BACKGROUND_LOCATION"});
        GROUPS.put("👥 Contatos", new String[]{
                "android.permission.READ_CONTACTS", "android.permission.WRITE_CONTACTS"});
        GROUPS.put("💬 SMS", new String[]{
                "android.permission.READ_SMS", "android.permission.SEND_SMS",
                "android.permission.RECEIVE_SMS"});
        GROUPS.put("📁 Arquivos e mídia", new String[]{
                "android.permission.READ_EXTERNAL_STORAGE",
                "android.permission.WRITE_EXTERNAL_STORAGE",
                "android.permission.READ_MEDIA_IMAGES",
                "android.permission.READ_MEDIA_VIDEO",
                "android.permission.READ_MEDIA_AUDIO",
                "android.permission.MANAGE_EXTERNAL_STORAGE"});
        GROUPS.put("📞 Telefone e chamadas", new String[]{
                "android.permission.READ_CALL_LOG", "android.permission.CALL_PHONE",
                "android.permission.READ_PHONE_STATE"});
        GROUPS.put("📅 Calendário", new String[]{
                "android.permission.READ_CALENDAR", "android.permission.WRITE_CALENDAR"});
        GROUPS.put("🏃 Atividade e sensores", new String[]{
                "android.permission.ACTIVITY_RECOGNITION",
                "android.permission.BODY_SENSORS"});
        GROUPS.put("🔵 Bluetooth e aparelhos próximos", new String[]{
                "android.permission.BLUETOOTH_CONNECT",
                "android.permission.BLUETOOTH_SCAN",
                "android.permission.NEARBY_WIFI_DEVICES"});
        GROUPS.put("🔔 Notificações", new String[]{
                "android.permission.POST_NOTIFICATIONS"});
        GROUPS.put("🆔 ID de publicidade", new String[]{
                "com.google.android.gms.permission.AD_ID",
                "android.permission.ACCESS_ADSERVICES_AD_ID",
                "android.permission.ACCESS_ADSERVICES_ATTRIBUTION"});
    }

    // Assinaturas de SDKs de rastreamento/anúncios (prefixos de classes
    // declaradas no manifesto de cada app). Varredura 100% offline, estilo
    // Exodus: presença da assinatura = SDK embutido, lido do próprio app.
    static final LinkedHashMap<String, String[]> TRACKERS = new LinkedHashMap<>();
    static {
        TRACKERS.put("Google (Ads/Analytics/Firebase)", new String[]{
                "com.google.android.gms.ads", "com.google.firebase.analytics",
                "com.google.android.gms.measurement", "com.google.firebase.crashlytics"});
        TRACKERS.put("Meta / Facebook", new String[]{
                "com.facebook.ads", "com.facebook.appevents", "com.facebook.analytics"});
        TRACKERS.put("TikTok / ByteDance", new String[]{
                "com.bytedance", "com.tiktok", "com.ss.android.ugc"});
        TRACKERS.put("Amazon Ads", new String[]{"com.amazon.device.ads", "com.amazon.aps"});
        TRACKERS.put("Microsoft", new String[]{"com.microsoft.appcenter", "com.microsoft.clarity"});
        TRACKERS.put("AppsFlyer", new String[]{"com.appsflyer"});
        TRACKERS.put("Adjust", new String[]{"com.adjust.sdk"});
        TRACKERS.put("Branch", new String[]{"io.branch"});
        TRACKERS.put("OneSignal", new String[]{"com.onesignal"});
        TRACKERS.put("Amplitude", new String[]{"com.amplitude"});
        TRACKERS.put("Mixpanel", new String[]{"com.mixpanel"});
        TRACKERS.put("Segment", new String[]{"com.segment.analytics"});
        TRACKERS.put("Sentry", new String[]{"io.sentry"});
        TRACKERS.put("AppLovin", new String[]{"com.applovin"});
        TRACKERS.put("Unity Ads", new String[]{"com.unity3d.ads", "com.unity3d.services"});
        TRACKERS.put("ironSource / Unity LevelPlay", new String[]{"com.ironsource"});
        TRACKERS.put("Vungle / Liftoff", new String[]{"com.vungle"});
        TRACKERS.put("Chartboost", new String[]{"com.chartboost"});
        TRACKERS.put("InMobi", new String[]{"com.inmobi"});
        TRACKERS.put("Flurry / Yahoo", new String[]{"com.flurry"});
        TRACKERS.put("Huawei Ads/Analytics", new String[]{
                "com.huawei.hms.ads", "com.huawei.hianalytics"});
        TRACKERS.put("Xiaomi", new String[]{"com.miui.analytics", "com.xiaomi.push"});
    }

    static class AppRow {
        String pkg, label, installer;
        boolean system, sideload;
        long firstInstall;
        int uid, sensitiveCount;
        Set<String> grantedGroups = new HashSet<>();
        Set<String> requestedPerms = new HashSet<>();
        Set<String> trackers = new HashSet<>();
        boolean hiddenIcon, bgLocation, preciseLocation;
        int spyScore;
        List<String> spyReasons = new ArrayList<>();
        // v4: identidade contextual (assinatura + instalador + flags)
        boolean systemFlag, updatedSystem, trustedVendor, identityInconsistent;
        boolean identityUnverified, installerReadFailed, enabled = true;
        int activityCount, serviceCount, independentScore, directDoorPoints;
        Set<String> signerHashes = new HashSet<>();
        Set<String> signerHistoryHashes = new HashSet<>();
        String signerHash, classification = "Não classificado", originKind = "desconhecida";
        String purpose = "desconhecida", riskCategory = "Informativo", recommendation = "";
        int category = -1; // ApplicationInfo.category (-1 = indefinida)
        Set<String> defaultRoles = new HashSet<>();
        Set<String> unexpectedGroups = new HashSet<>();
        // v4.2.1: permissões concedidas (reserva do AppOps no modo padrão) e sinais novos
        Set<String> grantedPerms = new HashSet<>();
        boolean platformSignedOutsideSystem, originScored;
    }

    /** Estado explícito de uma verificação (v4): falha de leitura nunca vira "seguro". */
    static class Check {
        String name, state, detail; // SEGURO | ALERTA | RISCO | NÃO VERIFICADO
        Check(String n, String st, String d) { name = n; state = st; detail = d; }
        boolean verified() { return !"NÃO VERIFICADO".equals(state); }
    }

    /** Provedor somente-leitura do relatório .txt (compartilhar sem permissão). */
    public static class ReportProvider extends ContentProvider {
        public boolean onCreate() { return true; }
        private File fileFor(Uri uri) {
            String name = uri.getLastPathSegment();
            if (name == null || name.contains("/") || name.contains("..")) return null;
            return new File(new File(getContext().getCacheDir(), "auditorias"), name);
        }
        public Cursor query(Uri uri, String[] proj, String sel, String[] args, String sort) {
            MatrixCursor c = new MatrixCursor(new String[]{
                    OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            File f = fileFor(uri);
            c.addRow(new Object[]{uri.getLastPathSegment(),
                    f != null && f.exists() ? f.length() : 0L});
            return c;
        }
        public String getType(Uri uri) { return "text/plain"; }
        public Uri insert(Uri uri, ContentValues v) { return null; }
        public int delete(Uri uri, String sel, String[] args) { return 0; }
        public int update(Uri uri, ContentValues v, String sel, String[] args) { return 0; }
        public ParcelFileDescriptor openFile(Uri uri, String mode)
                throws java.io.FileNotFoundException {
            File f = fileFor(uri);
            if (f == null || !f.exists()) throw new java.io.FileNotFoundException();
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
        }
    }

    LinearLayout root;
    private final ExecutorService auditWorker = Executors.newSingleThreadExecutor();
    private Future<?> pending;
    private int generation;
    private Audit displayed;
    private String detailPackage;
    private String searchText = "";
    private String pendingExport, pendingFile;
    String reportText = "";
    String reportFileName = "guardiao-auditoria.txt";
    // Navegação (Etapa 2): 0 Início, 1 Ameaças, 2 Apps, 3 Aparelho
    int currentTab = 0;
    boolean detailOpen = false;
    private final Runnable[] tabBuilders = new Runnable[4];
    ScrollView[] tabScrolls = new ScrollView[4];
    LinearLayout[] tabRoots = new LinearLayout[4];
    int[] tabScrollY = new int[4];
    java.util.Set<String> expandedGroups = new HashSet<>();
    boolean histExpanded = false;
    // Estado da última auditoria (alimenta dashboard e ficha do app)
    Map<String, AppRow> byPkg = new HashMap<>();
    List<AppRow> userApps = new ArrayList<>();
    List<String> accessibility = new ArrayList<>(), notifListeners = new ArrayList<>(),
            admins = new ArrayList<>();
    Set<String> overlayPkgs = new HashSet<>(), installerPkgs = new HashSet<>(),
            usagePkgs = new HashSet<>();
    List<Check> lastChecks = new ArrayList<>();

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    GradientDrawable round(int color, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(r)); return g;
    }
    TextView tv(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    Button btn(String s) {
        Button b = new Button(this);
        b.setText(s); b.setTextColor(0xFF0F172A); b.setTextSize(13);
        b.setBackground(round(ACC, 10)); b.setAllCaps(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        lp.setMargins(0, dp(8), dp(8), 0); b.setLayoutParams(lp);
        b.setPadding(dp(14), 0, dp(14), 0);
        return b;
    }
    Button btnSecondary(String s) {
        Button b = btn(s);
        GradientDrawable g = round(CARD2, 10);
        g.setStroke(dp(1), LINE);
        b.setBackground(g); b.setTextColor(TXT);
        return b;
    }
    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = round(CARD, 14);
        bg.setStroke(dp(1), LINE);
        c.setBackground(bg);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(10), 0, 0); c.setLayoutParams(lp);
        root.addView(c);
        return c;
    }
    void section(String title, String subtitle) {
        TextView t = tv(title, 19, TXT, true);
        t.setPadding(0, dp(22), 0, 0); root.addView(t);
        if (subtitle != null) root.addView(tv(subtitle, 13, MUT, false));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) pendingFile = b.getString("pendingFile");
        TextView loading = tv("Guardião do Aparelho", 26, TXT, true);
        loading.setBackgroundColor(BG);
        loading.setGravity(Gravity.CENTER);
        setContentView(loading);
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        // O relatório pode ultrapassar o limite de tamanho do Bundle.
        if (pendingFile != null) state.putString("pendingFile", pendingFile);
    }

    @Override public void onBackPressed() {
        if (detailOpen) { detailOpen = false; render(); }
        else if (currentTab != 0) { currentTab = 0; render(); }
        else super.onBackPressed();
    }
    @Override protected void onResume() {
        super.onResume();
        requestAudit(false);
    }

    @Override protected void onPause() {
        generation++;
        if (pending != null) pending.cancel(true);
        super.onPause();
    }

    @Override protected void onDestroy() {
        auditWorker.shutdownNow();
        super.onDestroy();
    }

    // Somente a thread principal publica resultados e altera Views.
    private void requestAudit(boolean manual) {
        if (pending != null && !pending.isDone()) pending.cancel(true);
        final int ticket = ++generation;
        final Audit previous = displayed;
        pending = auditWorker.submit(() -> {
            try {
                Audit result = collectAudit();
                if (!manual && result.sameReadings(previous)) return;
                runOnUiThread(() -> {
                    if (ticket != generation || isFinishing() || isDestroyed()) return;
                    displayed = result;
                    buildUI(result);
                    if (detailOpen && byPkg.containsKey(detailPackage)) showDetail(detailPackage);
                    else render();
                });
            } catch (CancellationException ignored) {
                // A tela saiu de primeiro plano ou há uma solicitação mais nova.
            } catch (RuntimeException failure) {
                runOnUiThread(() -> {
                    if (ticket != generation || isFinishing() || isDestroyed()) return;
                    if (displayed == null) {
                        Button retry = btn("Auditar de novo");
                        retry.setOnClickListener(v -> requestAudit(true));
                        setContentView(retry);
                    }
                    Toast.makeText(this, "Não consegui concluir a auditoria", Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private static void checkCancelled() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
    }

    // ---------- leitura do sistema ----------

    private List<AppRow> loadApps(Audit result) {
        List<AppRow> out = new ArrayList<>();
        PackageManager pm = getPackageManager();
        List<PackageInfo> pkgs;
        try {
            int flags = PackageManager.GET_PERMISSIONS
                    | PackageManager.GET_SERVICES | PackageManager.GET_RECEIVERS
                    | PackageManager.GET_PROVIDERS | PackageManager.GET_ACTIVITIES;
            if (Build.VERSION.SDK_INT >= 28)
                flags |= PackageManager.GET_SIGNING_CERTIFICATES;
            else
                flags |= PackageManager.GET_SIGNATURES;
            pkgs = pm.getInstalledPackages(flags);
        } catch (Exception e) { result.appsLoadFailed = true; return out; }
        for (PackageInfo pi : pkgs) {
            checkCancelled();
            if (pi.applicationInfo == null) { result.skippedPackages++; continue; }
            AppRow r = new AppRow();
            r.pkg = pi.packageName;
            r.uid = pi.applicationInfo.uid;
            r.label = String.valueOf(pm.getApplicationLabel(pi.applicationInfo));
            r.systemFlag = (pi.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            r.updatedSystem = (pi.applicationInfo.flags
                    & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
            // "system" (v3) = sistema puro, sem atualização; a classificação
            // contextual v4 usa systemFlag/updatedSystem/assinatura/instalador.
            r.system = r.systemFlag && !r.updatedSystem;
            r.category = pi.applicationInfo.category;
            fillSignerHashes(pi, r);
            r.firstInstall = pi.firstInstallTime;
            r.installer = installerOf(pm, r);
            r.enabled = pi.applicationInfo.enabled;
            r.activityCount = pi.activities == null ? 0 : pi.activities.length;
            r.serviceCount = pi.services == null ? 0 : pi.services.length;
            r.hiddenIcon = pm.getLaunchIntentForPackage(pi.packageName) == null;
            scanTrackers(pi, r);
            if (pi.requestedPermissions != null) {
                for (int i = 0; i < pi.requestedPermissions.length; i++) {
                    r.requestedPerms.add(pi.requestedPermissions[i]);
                    boolean granted = pi.requestedPermissionsFlags != null
                            && i < pi.requestedPermissionsFlags.length
                            && (pi.requestedPermissionsFlags[i]
                                & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0;
                    if (!granted) continue;
                    r.grantedPerms.add(pi.requestedPermissions[i]);
                    if ("android.permission.ACCESS_BACKGROUND_LOCATION"
                            .equals(pi.requestedPermissions[i])) r.bgLocation = true;
                    if ("android.permission.ACCESS_FINE_LOCATION"
                            .equals(pi.requestedPermissions[i])) r.preciseLocation = true;
                    for (Map.Entry<String, String[]> g : GROUPS.entrySet()) {
                        for (String perm : g.getValue())
                            if (perm.equals(pi.requestedPermissions[i]))
                                r.grantedGroups.add(g.getKey());
                    }
                }
            }
            r.sensitiveCount = r.grantedGroups.size();
            out.add(r);
        }
        classifyAll(out);
        Collections.sort(out, new Comparator<AppRow>() {
            public int compare(AppRow a, AppRow b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return out;
    }

    static String hashSignature(Signature sig) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray());
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format(Locale.ROOT, "%02x", b));
            return hex.toString();
        } catch (Exception e) { return null; }
    }

    /**
     * Conjuntos completos de certificados (v4.1): atuais (contents signers,
     * incluindo múltiplos assinantes) e histórico inteiro de rotação.
     * Assinatura diferente da referência NÃO é fraude por si só; ilegível
     * (conjunto vazio) é identidade não verificada, nunca inconsistente.
     */
    static void fillSignerHashes(PackageInfo pi, AppRow r) {
        List<String> current = new ArrayList<>(), history = new ArrayList<>(),
                legacy = new ArrayList<>();
        boolean multiple = false;
        try {
            if (Build.VERSION.SDK_INT >= 28 && pi.signingInfo != null) {
                SigningInfo si = pi.signingInfo;
                addHashes(si.getApkContentsSigners(), current);
                multiple = si.hasMultipleSigners();
                if (!multiple) addHashes(si.getSigningCertificateHistory(), history);
            }
            if (current.isEmpty()) addHashes(pi.signatures, legacy);
        } catch (Exception ignored) { /* conjunto vazio = não verificado */ }
        applySignerHashes(r, current, history, multiple, legacy);
    }

    static void addHashes(Signature[] sigs, List<String> out) {
        if (sigs == null) return;
        for (Signature sig : sigs) {
            String h = sig == null ? null : hashSignature(sig);
            if (h != null) out.add(h);
        }
    }

    /**
     * v4.2.1: regra dos conjuntos isolada da API (testável na JVM).
     * Atuais = todos os assinantes; histórico de rotação só vale com
     * assinante único (API do Android); legado (pré-28) só se não houver atuais.
     */
    static void applySignerHashes(AppRow r, List<String> current, List<String> history,
                                  boolean multipleSigners, List<String> legacy) {
        if (current != null) r.signerHashes.addAll(current);
        if (!multipleSigners && history != null) r.signerHistoryHashes.addAll(history);
        if (r.signerHashes.isEmpty() && legacy != null) r.signerHashes.addAll(legacy);
        r.signerHistoryHashes.addAll(r.signerHashes);
        List<String> sorted = new ArrayList<>(r.signerHashes);
        Collections.sort(sorted);
        r.signerHash = sorted.isEmpty() ? null
                : sorted.get(0).substring(0, Math.min(16, sorted.get(0).length()));
    }

    static Set<String> allSignerHashes(AppRow r) {
        Set<String> all = new HashSet<>(r.signerHistoryHashes);
        all.addAll(r.signerHashes);
        if (all.isEmpty() && r.signerHash != null) all.add(r.signerHash);
        return all;
    }
    static boolean intersects(Set<String> a, Set<String> b) {
        if (a == null || b == null) return false;
        for (String h : a) if (b.contains(h)) return true;
        return false;
    }
    static boolean claimsGoogle(AppRow r) {
        return r.pkg.startsWith("com.google.") || r.pkg.startsWith("com.android.vending");
    }
    static boolean claimsSamsung(AppRow r) {
        return r.pkg.startsWith("com.samsung.") || r.pkg.startsWith("com.sec.");
    }
    static boolean knownStoreInstaller(AppRow r) {
        return r.installer != null && KNOWN_STORES.contains(r.installer);
    }

    static final Set<String> KNOWN_STORES = new HashSet<>(java.util.Arrays.asList(
            "com.android.vending", "com.sec.android.app.samsungapps",
            "com.amazon.venezia", "com.aurora.store", "org.fdroid.fdroid",
            "com.huawei.appmarket", "com.xiaomi.market", "com.oppo.market",
            "com.bbk.appstore", "com.vivo.appstore"));
    static final Set<String> PACKAGE_INSTALLERS = new HashSet<>(java.util.Arrays.asList(
            "com.google.android.packageinstaller", "com.android.packageinstaller",
            "com.samsung.android.packageinstaller",
            "com.google.android.permissioncontroller"));

    /**
     * Classificação contextual v4.1: referências são CONJUNTOS de hashes
     * derivados dos componentes de sistema do próprio aparelho (Google e
     * Samsung assinam apps diferentes com chaves diferentes — uma única
     * referência marcava apps legítimos como fraude na v4). Inconsistência
     * exige evidência combinada: alega fabricante + nenhum certificado
     * (atual ou histórico) no conjunto + não é sistema/atualizado do
     * sistema + instalador NÃO é loja conhecida + leitura do instalador
     * não falhou. App de fabricante via loja conhecida com chave própria
     * = identidade não verificada pela referência, sem penalidade.
     */
    static void classifyAll(List<AppRow> apps) {
        Set<String> platform = new HashSet<>(), googleRaw = new HashSet<>(),
                samsungRaw = new HashSet<>();
        for (AppRow r : apps) {
            if ("android".equals(r.pkg)) platform.addAll(allSignerHashes(r));
            if (r.systemFlag && claimsGoogle(r)) googleRaw.addAll(allSignerHashes(r));
            if (r.systemFlag && claimsSamsung(r)) samsungRaw.addAll(allSignerHashes(r));
        }
        // v4.2: certificado presente nos dois conjuntos (ou o da plataforma)
        // NÃO prova fabricante — na v4.1 ele contaminava as referências e
        // Samsung/Monotype de sistema saíam como "Google autenticado".
        // Referências exclusivas = só o que é de um fabricante e não é
        // plataforma; o restante vira "compartilhado", sem rótulo de marca.
        Set<String> shared = new HashSet<>(googleRaw);
        shared.retainAll(samsungRaw);
        shared.addAll(platform);
        Set<String> google = new HashSet<>(googleRaw);
        google.removeAll(samsungRaw); google.removeAll(platform);
        Set<String> samsung = new HashSet<>(samsungRaw);
        samsung.removeAll(googleRaw); samsung.removeAll(platform);
        for (AppRow r : apps) classify(r, platform, google, samsung, shared);
    }

    /** Compatibilidade: referência única vira conjunto de um elemento. */
    static void classify(AppRow r, String platformSigner,
                         String googleSigner, String samsungSigner) {
        Set<String> p = new HashSet<>(), g = new HashSet<>(), sm = new HashSet<>();
        if (platformSigner != null) p.add(platformSigner);
        if (googleSigner != null) g.add(googleSigner);
        if (samsungSigner != null) sm.add(samsungSigner);
        // Testes/legado: signerHash avulso entra no conjunto.
        if (r.signerHashes.isEmpty() && r.signerHash != null) {
            r.signerHashes.add(r.signerHash);
            r.signerHistoryHashes.add(r.signerHash);
        }
        classify(r, p, g, sm, new HashSet<String>());
    }

    static void classify(AppRow r, Set<String> platformSigners,
                         Set<String> googleSigners, Set<String> samsungSigners) {
        classify(r, platformSigners, googleSigners, samsungSigners,
                new HashSet<String>());
    }

    /**
     * Âncoras offline (P3, v4.2.1): SHA-256 de certificados Google reais,
     * observados no Google Play Services/Play Store do aparelho auditado
     * (f0fd6c5b… histórico do GMS; 7ce83c1b… atual do GMS e da Play Store).
     * Embutidos no app: nada é consultado na rede.
     */
    static final Set<String> GOOGLE_ANCHORS = new HashSet<>(java.util.Arrays.asList(
            "f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83",
            "7ce83c1b71f3d572fed04c8d40c5cb10ff75e6d87d9df6fbd53f0468c2905053"));

    static void classify(AppRow r, Set<String> platformSigners,
                         Set<String> googleSigners, Set<String> samsungSigners,
                         Set<String> sharedSigners) {
        boolean claimsGoogle = claimsGoogle(r), claimsSamsung = claimsSamsung(r);
        Set<String> mine = allSignerHashes(r);
        boolean signerKnown = !mine.isEmpty();
        boolean signerIsPlatform = intersects(mine, platformSigners);
        boolean anchoredGoogle = intersects(mine, GOOGLE_ANCHORS);
        boolean localGoogle = intersects(mine, googleSigners);
        boolean signerIsGoogle = anchoredGoogle || localGoogle;
        boolean signerIsSamsung = intersects(mine, samsungSigners);
        boolean signerShared = intersects(mine, sharedSigners);
        // Origem de instalação — falha de leitura ≠ origem desconhecida.
        if (r.installerReadFailed) r.originKind = "não verificada";
        else if ("com.android.vending".equals(r.installer)) r.originKind = "Play Store";
        else if (r.installer != null && KNOWN_STORES.contains(r.installer))
            r.originKind = "outra loja conhecida";
        else if (r.installer != null && PACKAGE_INSTALLERS.contains(r.installer))
            r.originKind = "manual (APK)";
        else if (r.installer == null)
            r.originKind = r.systemFlag ? "pré-instalado" : "desconhecida";
        else r.originKind = "instalador: " + r.installer;
        r.sideload = !r.systemFlag && !r.installerReadFailed
                && !"com.android.vending".equals(r.installer);
        // G3 (v4.2.1): fora do sistema e fora de loja conhecida, a referência
        // derivada do próprio aparelho não basta (um pré-instalado com nome
        // de fabricante poderia contaminá-la); só âncora offline dá confiança.
        boolean localOnlyUnanchored = !r.systemFlag && !knownStoreInstaller(r);
        boolean googleTrusted = anchoredGoogle || (localGoogle && !localOnlyUnanchored);
        boolean samsungTrusted = signerIsSamsung && !localOnlyUnanchored;
        // Google sempre tem referência (âncoras embutidas).
        boolean refKnown = claimsGoogle || (claimsSamsung && !samsungSigners.isEmpty());
        // F1 (v4.2.1): certificado de plataforma/compartilhado NÃO protege
        // impostor — eles estão fora das referências de marca de propósito.
        r.identityInconsistent = !r.systemFlag && !r.updatedSystem && signerKnown
                && refKnown && !knownStoreInstaller(r) && !r.installerReadFailed
                && ((claimsGoogle && !signerIsGoogle)
                 || (claimsSamsung && !signerIsSamsung));
        r.platformSignedOutsideSystem = !r.systemFlag && !r.updatedSystem && signerIsPlatform;
        if (r.identityInconsistent) {
            r.classification = "Identidade inconsistente";
            r.trustedVendor = false;
        } else if (r.platformSignedOutsideSystem) {
            r.classification = "Assinatura de plataforma fora do sistema (incomum — confira)";
            r.trustedVendor = false;
        } else if (signerIsPlatform && r.systemFlag) {
            // Assinatura de plataforma não prova fabricante (Samsung assina
            // a maior parte do sistema com ela): rótulo sem marca.
            r.classification = "Componente de sistema — assinatura de plataforma";
            r.trustedVendor = true;
        } else if (anchoredGoogle && claimsGoogle) {
            r.classification = "Assinatura Google conhecida (âncora offline embutida)";
            r.trustedVendor = true;
        } else if (googleTrusted && claimsGoogle) {
            // Compatibilidade com referência local ≠ fabricante comprovado.
            r.classification = "Assinatura compatível com referência Google";
            r.trustedVendor = true;
        } else if (samsungTrusted && claimsSamsung) {
            r.classification = "Assinatura compatível com referência Samsung";
            r.trustedVendor = true;
        } else if (signerShared && r.systemFlag) {
            r.classification = "Componente de sistema — certificado "
                    + "compartilhado entre fabricantes";
            r.trustedVendor = true;
        } else if ((claimsGoogle && localGoogle) || (claimsSamsung && signerIsSamsung)) {
            r.classification = "Assinatura igual à referência local do aparelho, sem âncora "
                    + "(fora do sistema e de loja conhecida: não tratada como confiável)";
            r.trustedVendor = false;
        } else if (claimsGoogle && knownStoreInstaller(r)) {
            r.classification = "Google via loja conhecida (assinatura própria; "
                    + "identidade não verificada pela referência)";
            r.trustedVendor = false;
        } else if (claimsSamsung && knownStoreInstaller(r)) {
            r.classification = "Samsung via loja conhecida (assinatura própria; "
                    + "identidade não verificada pela referência)";
            r.trustedVendor = false;
        } else if (r.systemFlag && r.updatedSystem) {
            r.classification = "Pré-instalado atualizado";
            r.trustedVendor = false;
        } else if (r.systemFlag) {
            r.classification = "Pré-instalado (sistema)";
            r.trustedVendor = false;
        } else if ("Play Store".equals(r.originKind)) {
            r.classification = "Terceiro via Play Store";
            r.trustedVendor = false;
        } else if ("outra loja conhecida".equals(r.originKind)) {
            r.classification = "Terceiro via outra loja";
            r.trustedVendor = false;
        } else if ("manual (APK)".equals(r.originKind)) {
            r.classification = "Instalado manualmente (APK)";
            r.trustedVendor = false;
        } else if ("não verificada".equals(r.originKind)) {
            r.classification = "Origem não verificada (falha de leitura)";
            r.trustedVendor = false;
        } else {
            r.classification = "Origem desconhecida";
            r.trustedVendor = false;
        }
        // Alega fabricante, não é inconsistente e não ganhou confiança =
        // identidade não verificada (diferente ≠ fraude).
        r.identityUnverified = !r.identityInconsistent && (claimsGoogle || claimsSamsung)
                && !r.trustedVendor;
    }

    private String installerOf(PackageManager pm, AppRow r) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                return pm.getInstallSourceInfo(r.pkg).getInstallingPackageName();
            }
            return pm.getInstallerPackageName(r.pkg);
        } catch (Exception e) { r.installerReadFailed = true; return null; }
    }

    boolean isSystemPkg(String pkg, Map<String, AppRow> byPkg) {
        AppRow r = byPkg.get(pkg);
        return r != null && r.system;
    }
    String labelOf(String pkg, Map<String, AppRow> byPkg) {
        AppRow r = byPkg.get(pkg);
        return r != null ? r.label : pkg;
    }

    /** Componentes "pacote/classe" de uma configuração segura separada por ':' */
    /** null = NÃO VERIFICADO (falha de leitura), nunca lista vazia disfarçada. */
    List<String> secureComponents(String key) {
        List<String> out = new ArrayList<>();
        try {
            String v = Settings.Secure.getString(getContentResolver(), key);
            if (v == null || v.isEmpty()) return out;
            for (String part : v.split(":")) {
                ComponentName cn = ComponentName.unflattenFromString(part);
                if (cn != null && !out.contains(cn.getPackageName()))
                    out.add(cn.getPackageName());
            }
        } catch (Exception e) { return null; }
        return out;
    }

    /** null = NÃO VERIFICADO (AppOps falhou), nunca "não permitido" disfarçado. */
    Boolean appOpAllowed(Audit result, String op, AppRow r, String fallbackPerm) {
        try {
            AppOpsManager ao = (AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
            return opAllowedFromMode(ao.checkOpNoThrow(op, r.uid, r.pkg), r, fallbackPerm);
        } catch (Exception e) { result.appOpsFailures++; return null; }
    }

    /**
     * F8 (v4.2.1): no modo padrão (MODE_DEFAULT) o Android decide pela
     * permissão concedida (pré-instalados, alvo antigo); antes isso era
     * contado como "não permitido" e podia esconder overlay/uso.
     */
    static boolean opAllowedFromMode(int mode, AppRow r, String fallbackPerm) {
        if (mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_FOREGROUND)
            return true;
        if (mode == AppOpsManager.MODE_DEFAULT)
            return fallbackPerm != null && r.grantedPerms.contains(fallbackPerm);
        return false;
    }

    String systemProp(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method m = sp.getMethod("get", String.class, String.class);
            String v = (String) m.invoke(null, key, "");
            return v == null || v.isEmpty() ? null : v;
        } catch (Exception e) { return null; }
    }

    void scanTrackers(PackageInfo pi, AppRow r) {
        List<String> classes = new ArrayList<>();
        if (pi.services != null) for (ServiceInfo x : pi.services) classes.add(x.name);
        if (pi.receivers != null) for (ActivityInfo x : pi.receivers) classes.add(x.name);
        if (pi.activities != null) for (ActivityInfo x : pi.activities) classes.add(x.name);
        if (pi.providers != null) for (ProviderInfo x : pi.providers) classes.add(x.name);
        for (Map.Entry<String, String[]> t : TRACKERS.entrySet())
            for (String cls : classes) {
                if (cls == null) continue;
                for (String prefix : t.getValue())
                    if (cls.startsWith(prefix)) r.trackers.add(t.getKey());
            }
    }

    /**
     * Finalidade aparente (v4): categoria declarada no manifesto
     * (ApplicationInfo.category), papel padrão no sistema e, como sinal
     * fraco complementar, palavras do pacote. Nunca decide sozinha.
     */
    static String purposeOf(AppRow r) {
        if (r.defaultRoles.contains("sms")) return "mensagens (SMS padrão)";
        if (r.defaultRoles.contains("dialer")) return "telefone (padrão)";
        if (r.defaultRoles.contains("browser")) return "navegador (padrão)";
        if (r.defaultRoles.contains("assistant")) return "assistente (padrão)";
        if (r.defaultRoles.contains("home")) return "tela inicial (padrão)";
        switch (r.category) {
            case ApplicationInfo.CATEGORY_SOCIAL: return "social/mensagens";
            case ApplicationInfo.CATEGORY_MAPS: return "mapas/navegação";
            case ApplicationInfo.CATEGORY_PRODUCTIVITY: return "produtividade";
            case ApplicationInfo.CATEGORY_IMAGE: return "imagem/foto";
            case ApplicationInfo.CATEGORY_VIDEO: return "vídeo";
            case ApplicationInfo.CATEGORY_AUDIO: return "áudio/música";
            case ApplicationInfo.CATEGORY_GAME: return "jogo";
            case ApplicationInfo.CATEGORY_NEWS: return "notícias";
            case ApplicationInfo.CATEGORY_ACCESSIBILITY: return "acessibilidade/automação";
            default: break;
        }
        String pkg = r.pkg.toLowerCase(Locale.ROOT);
        if (pkg.contains("whatsapp") || pkg.contains("telegram")
                || pkg.contains("signal") || pkg.contains("messenger"))
            return "social/mensagens";
        if (pkg.contains("chrome") || pkg.contains("firefox")
                || pkg.contains("browser") || pkg.contains("brave"))
            return "navegador";
        if (pkg.contains("tasker") || pkg.contains("macrodroid")
                || pkg.contains("automate"))
            return "acessibilidade/automação";
        if (pkg.contains("font")) return "fontes/temas";
        return "desconhecida";
    }

    /** Grupos esperados para a finalidade — permissão esperada não penaliza. */
    static Set<String> expectedGroups(String purpose) {
        Set<String> e = new HashSet<>();
        e.add("🔔 Notificações");
        if (purpose.startsWith("social") || purpose.startsWith("mensagens")) {
            e.add("📷 Câmera"); e.add("🎙️ Microfone"); e.add("👥 Contatos");
            e.add("📁 Arquivos e mídia"); e.add("📍 Localização");
            e.add("💬 SMS"); e.add("📞 Telefone e chamadas");
        } else if (purpose.startsWith("navegador")) {
            e.add("📷 Câmera"); e.add("🎙️ Microfone"); e.add("📍 Localização");
            e.add("📁 Arquivos e mídia");
        } else if (purpose.startsWith("mapas")) {
            e.add("📍 Localização"); e.add("🔵 Bluetooth e aparelhos próximos");
            e.add("🏃 Atividade e sensores");
        } else if (purpose.startsWith("produtividade")) {
            e.add("📁 Arquivos e mídia"); e.add("📅 Calendário");
            e.add("👥 Contatos"); e.add("📷 Câmera");
        } else if (purpose.startsWith("imagem") || purpose.startsWith("vídeo")) {
            e.add("📷 Câmera"); e.add("🎙️ Microfone"); e.add("📁 Arquivos e mídia");
            e.add("📍 Localização");
        } else if (purpose.startsWith("áudio")) {
            e.add("🎙️ Microfone"); e.add("📁 Arquivos e mídia");
            e.add("🔵 Bluetooth e aparelhos próximos");
        } else if (purpose.startsWith("telefone")) {
            e.add("📞 Telefone e chamadas"); e.add("👥 Contatos");
            e.add("🎙️ Microfone"); e.add("💬 SMS");
        } else if (purpose.startsWith("assistente")) {
            e.add("🎙️ Microfone"); e.add("👥 Contatos"); e.add("📍 Localização");
            e.add("📅 Calendário"); e.add("📞 Telefone e chamadas");
        } else if (purpose.startsWith("jogo")) {
            e.add("🏃 Atividade e sensores");
            e.add("🔵 Bluetooth e aparelhos próximos");
        }
        return e;
    }

    static final Set<String> HIGH_GROUPS = new HashSet<>(java.util.Arrays.asList(
            "💬 SMS", "🎙️ Microfone", "📷 Câmera", "👥 Contatos",
            "📞 Telefone e chamadas", "📍 Localização"));

    /**
     * Sem ícone só é sinal quando é app de usuário com interface esperada
     * (tem atividades), fora de sistema/atualizado, sem assinatura compatível e não
     * componente de fabricante vindo de loja conhecida (Carrier Services,
     * SafetyCore e módulos auxiliares não têm tela inicial de propósito).
     * Mesmo critério na pontuação e na ficha do app.
     */
    static boolean iconSuspicious(AppRow r) {
        return r.hiddenIcon && r.enabled && !r.systemFlag && !r.updatedSystem
                && !r.trustedVendor && r.activityCount > 0
                && !((claimsGoogle(r) || claimsSamsung(r)) && knownStoreInstaller(r));
    }

    /**
     * Contribuição contextual à Segurança SEM dupla penalização (v4.1):
     * só evidência independente das portas já deduzidas diretamente
     * (acessibilidade/admin/notificações/instalador). Identidade e origem
     * não têm dedução direta — entram só aqui, via independentScore.
     * Alto independente (≥45)=8, Suspeito (≥25)=4, Atenção (≥10)=1, teto 16.
     */
    static int contextualDeduction(List<AppRow> apps) {
        int sum = 0;
        for (AppRow r : apps)
            sum += r.independentScore >= 45 ? 8
                    : r.independentScore >= 25 ? 4
                    : r.independentScore >= 10 ? 1 : 0;
        return Math.min(16, sum);
    }

    static boolean pureSystem(AppRow r) { return r.systemFlag && !r.updatedSystem; }

    /**
     * F3 (v4.2.1): predicado ÚNICO das portas diretas (acessibilidade/admin/
     * notificações/instalador). Porta deduzida direto na Segurança sai do
     * risco independente; porta NÃO deduzida direto fica no independente
     * (nunca some em silêncio, nunca conta duas vezes). Sistema puro e
     * assinatura compatível não deduzem direto, salvo identidade inconsistente.
     */
    static boolean countsAsDirectDoor(AppRow r) {
        return r.identityInconsistent || (!r.trustedVendor && !pureSystem(r));
    }

    static boolean messagingPurpose(String p) {
        return p.startsWith("social") || p.startsWith("mensagens");
    }

    /**
     * M1+M2 (v4.2.1): "2+ permissões incompatíveis" na Privacidade só com
     * finalidade conhecida e fora de componente de plataforma com assinatura
     * compatível (a categoria do manifesto não descreve GMS/Play Store).
     * Localização em 2º plano desses componentes continua contando.
     */
    static boolean countsForIncompatiblePrivacy(AppRow r) {
        if ("desconhecida".equals(r.purpose)) return false;
        if (r.trustedVendor && r.systemFlag && !r.identityInconsistent) return false;
        return r.unexpectedGroups.size() >= 2;
    }

    /** Entradas medidas da auditoria (null = não exposto/NÃO VERIFICADO). */
    static class ScoreInput {
        boolean appsLoadFailed; int appsRead;
        Boolean lockSecure, biometric, vpn, bootState;
        Integer patchMonths, adb, devOpts;
        String dnsMode;
        boolean accVerified = true, adminsVerified = true, notifVerified = true;
        int accUser, adminUser, notifUser, installersCounted, overlayCount, usageCount;
        int appOpsFailures, unknownOrigin, unknownScored, unverifiedOrigin;
        int spyAlerts, spyAttention;
        List<AppRow> userApps = new ArrayList<>();
    }

    static class ScoreResult {
        int security = 100, privacy = 100, reliability, measured, totalChecks, contextual;
        boolean hasScore, provisional;
        int appsWithTrackers, heavyTrackers, adIdApps, bgLocUnexpected, incompatibleApps;
        List<String> secDeductions = new ArrayList<>(), privDeductions = new ArrayList<>();
        List<Check> checks = new ArrayList<>();
    }

    /**
     * v4.2.1: fórmulas de Segurança, Privacidade e Confiabilidade num método
     * estático e puro (testado na JVM), sem mudar a estrutura documentada.
     */
    static ScoreResult computeScores(ScoreInput in) {
        ScoreResult s = new ScoreResult();
        List<AppRow> ua = in.userApps == null ? new ArrayList<AppRow>() : in.userApps;
        for (AppRow r : ua) {
            if (!r.trackers.isEmpty()) s.appsWithTrackers++;
            if (r.trackers.size() >= 5) s.heavyTrackers++;
            if (r.grantedGroups.contains("🆔 ID de publicidade")) s.adIdApps++;
            // M3: mesma exceção de finalidade do motor (mapas e mensagens/SMS padrão)
            if (r.bgLocation && !r.purpose.startsWith("mapas")
                    && !messagingPurpose(r.purpose)) s.bgLocUnexpected++;
            if (countsForIncompatiblePrivacy(r)) s.incompatibleApps++;
        }
        boolean appOpsVerified = in.appOpsFailures == 0;
        List<Check> checks = s.checks;
        checks.add(new Check("Lista de apps e assinaturas",
                in.appsLoadFailed ? "NÃO VERIFICADO" : "SEGURO",
                in.appsLoadFailed ? "PackageManager falhou" : in.appsRead + " apps lidos"));
        checks.add(new Check("Bloqueio de tela",
                in.lockSecure == null ? "NÃO VERIFICADO" : in.lockSecure ? "SEGURO" : "RISCO",
                in.lockSecure == null ? "não exposto" : in.lockSecure ? "ativo" : "inativo"));
        checks.add(new Check("Biometria",
                in.biometric == null ? "NÃO VERIFICADO" : in.biometric ? "SEGURO" : "ALERTA",
                in.biometric == null ? "não exposto"
                        : in.biometric ? "cadastrada" : "não cadastrada"));
        checks.add(new Check("Patch de segurança",
                in.patchMonths == null ? "NÃO VERIFICADO"
                        : in.patchMonths > 6 ? "RISCO" : in.patchMonths > 3 ? "ALERTA" : "SEGURO",
                in.patchMonths == null ? "não exposto" : in.patchMonths + " mês(es)"));
        checks.add(new Check("Depuração USB",
                in.adb == null ? "NÃO VERIFICADO" : in.adb == 1 ? "RISCO" : "SEGURO",
                in.adb == null ? "não exposto" : in.adb == 1 ? "ligada" : "desligada"));
        checks.add(new Check("Opções de desenvolvedor",
                in.devOpts == null ? "NÃO VERIFICADO" : in.devOpts == 1 ? "ALERTA" : "SEGURO",
                in.devOpts == null ? "não exposto" : in.devOpts == 1 ? "ligadas" : "desligadas"));
        checks.add(new Check("Acessibilidade",
                !in.accVerified ? "NÃO VERIFICADO" : in.accUser > 0 ? "ALERTA" : "SEGURO",
                !in.accVerified ? "falha de leitura" : in.accUser
                        + " app(s) contados (fora de sistema puro/assinatura compatível)"));
        checks.add(new Check("Administradores",
                !in.adminsVerified ? "NÃO VERIFICADO" : in.adminUser > 0 ? "RISCO" : "SEGURO",
                !in.adminsVerified ? "falha de leitura" : in.adminUser + " app(s)"));
        checks.add(new Check("Ouvintes de notificação",
                !in.notifVerified ? "NÃO VERIFICADO" : in.notifUser > 0 ? "ALERTA" : "SEGURO",
                !in.notifVerified ? "falha de leitura" : in.notifUser + " app(s)"));
        checks.add(new Check("Poderes especiais (AppOps)",
                !appOpsVerified ? "NÃO VERIFICADO"
                        : in.installersCounted > 0 ? "ALERTA" : "SEGURO",
                (appOpsVerified ? "" : in.appOpsFailures + " leitura(s) falharam; medidos: ")
                        + in.installersCounted + " instalador(es) contado(s), "
                        + in.overlayCount + " com overlay, "
                        + in.usageCount + " com acesso ao uso"));
        checks.add(new Check("Origem dos apps",
                in.appsLoadFailed || in.unverifiedOrigin > 0 ? "NÃO VERIFICADO"
                        : in.unknownOrigin > 0 ? "ALERTA" : "SEGURO",
                in.unknownOrigin + " desconhecida(s) (" + in.unknownScored
                        + " pontuaram), " + in.unverifiedOrigin
                        + " não verificada(s) por falha de leitura"));
        checks.add(new Check("Risco contextual dos apps",
                in.appsLoadFailed ? "NÃO VERIFICADO"
                        : in.spyAlerts > 0 ? "RISCO"
                        : in.spyAttention > 0 ? "ALERTA" : "SEGURO",
                in.spyAlerts + " suspeito(s)/alto risco, "
                        + in.spyAttention + " em atenção"));
        checks.add(new Check("Rastreadores (privacidade)",
                in.appsLoadFailed ? "NÃO VERIFICADO"
                        : s.heavyTrackers > 0 ? "ALERTA" : "SEGURO",
                s.appsWithTrackers + "/" + ua.size()
                        + " apps não-sistema-puro com rastreador"));
        checks.add(new Check("VPN",
                in.vpn == null ? "NÃO VERIFICADO" : "SEGURO",
                in.vpn == null ? "não exposto" : in.vpn ? "ativa" : "nenhuma detectada"));
        checks.add(new Check("DNS privado",
                in.dnsMode == null ? "NÃO VERIFICADO" : "SEGURO",
                in.dnsMode == null ? "não exposto" : in.dnsMode));
        checks.add(new Check("Boot verificado",
                in.bootState == null ? "NÃO VERIFICADO" : in.bootState ? "SEGURO" : "RISCO",
                in.bootState == null ? "não exposto"
                        : in.bootState ? "verificado" : "não verificado"));
        for (Check c : checks) if (c.verified()) s.measured++;
        s.totalChecks = checks.size();
        s.reliability = s.totalChecks == 0 ? 0 : s.measured * 100 / s.totalChecks;
        s.hasScore = s.reliability >= 60 && !in.appsLoadFailed;
        s.provisional = s.hasScore && s.reliability < 85;

        if (in.lockSecure != null && !in.lockSecure) { s.security -= 25;
            s.secDeductions.add("-25 sem bloqueio de tela seguro"); }
        if (in.biometric != null && !in.biometric) { s.security -= 10;
            s.secDeductions.add("-10 sem biometria cadastrada"); }
        if (in.patchMonths != null && in.patchMonths > 3) {
            int d = in.patchMonths > 12 ? 20 : in.patchMonths > 6 ? 10 : 5;
            s.security -= d;
            s.secDeductions.add("-" + d + " patch de segurança com " + in.patchMonths + " meses"); }
        if (in.adb != null && in.adb == 1) { s.security -= 10;
            s.secDeductions.add("-10 depuração USB ligada"); }
        if (in.devOpts != null && in.devOpts == 1) { s.security -= 5;
            s.secDeductions.add("-5 opções de desenvolvedor ligadas"); }
        if (in.accVerified && in.accUser > 0) { int d = Math.min(12, in.accUser * 6);
            s.security -= d;
            s.secDeductions.add("-" + d + " acessibilidade ativa em " + in.accUser
                    + " app(s) fora de sistema puro/assinatura compatível"); }
        if (in.adminsVerified && in.adminUser > 0) { int d = Math.min(10, in.adminUser * 10);
            s.security -= d;
            s.secDeductions.add("-" + d + " administrador do dispositivo ativo"); }
        if (in.notifVerified && in.notifUser > 0) { int d = Math.min(8, in.notifUser * 4);
            s.security -= d;
            s.secDeductions.add("-" + d + " ouvinte(s) de notificação ativo(s)"); }
        // F10: instalador medido deduz mesmo com falha parcial do AppOps
        // (a falha continua derrubando a Confiabilidade via NÃO VERIFICADO).
        if (in.installersCounted > 0) {
            int d = Math.min(10, in.installersCounted * 5); s.security -= d;
            s.secDeductions.add("-" + d + " app(s) podem instalar outros apps"
                    + (appOpsVerified ? "" : " (medição parcial: " + in.appOpsFailures
                    + " leitura(s) do AppOps falharam)")); }
        s.contextual = contextualDeduction(ua);
        if (s.contextual > 0) { s.security -= s.contextual;
            s.secDeductions.add("-" + s.contextual + " risco contextual independente "
                    + "dos apps (identidade/origem/ícone/overlay/permissões; portas "
                    + "já deduzidas não entram de novo)"); }
        // Privacidade: rastreador é indicador de coleta, não malware.
        if (!ua.isEmpty() && s.appsWithTrackers > 0) {
            int pct = s.appsWithTrackers * 100 / ua.size();
            int d = pct > 75 ? 15 : pct > 50 ? 10 : pct > 25 ? 5 : 0;
            if (d > 0) { s.privacy -= d;
                s.privDeductions.add("-" + d + " " + pct
                        + "% dos apps não-sistema-puro têm rastreador embutido"); }
        }
        if (s.heavyTrackers > 0) { int d = Math.min(10, s.heavyTrackers * 2);
            s.privacy -= d;
            s.privDeductions.add("-" + d + " app(s) com 5+ empresas rastreando"); }
        if (s.adIdApps > 0) { int d = Math.min(5, s.adIdApps); s.privacy -= d;
            s.privDeductions.add("-" + d + " app(s) com acesso ao ID de publicidade"); }
        if (s.bgLocUnexpected > 0) { int d = Math.min(9, s.bgLocUnexpected * 3);
            s.privacy -= d;
            s.privDeductions.add("-" + d + " app(s) com localização em 2º plano "
                    + "sem finalidade que explique"); }
        if (s.incompatibleApps > 0) { int d = Math.min(10, s.incompatibleApps * 2);
            s.privacy -= d;
            s.privDeductions.add("-" + d + " app(s) com 2+ permissões "
                    + "incompatíveis com a finalidade"); }
        s.security = Math.max(0, s.security);
        s.privacy = Math.max(0, s.privacy);
        return s;
    }

    /**
     * Motor de risco contextual v4 (substitui a soma cega da v3).
     * Categorias: Informativo (<10), Atenção (10–24), Suspeito (25–44),
     * Alto risco (≥45). "Evidência confirmada" NUNCA é atribuída: sem
     * análise de comportamento/rede (offline, sem INTERNET) não existe
     * evidência verificável suficiente — sinal não é prova de malware.
     * Sinais esperados para a finalidade pontuam pouco ou nada; fabricante
     * com assinatura compatível fica em Informativo, salvo inconsistência.
     */
    static void scoreSpy(AppRow r, List<String> accessibility, List<String> notif,
                  List<String> admins, Set<String> overlayPkgs,
                  Set<String> installerPkgs, Set<String> usagePkgs) {
        r.purpose = purposeOf(r);
        Set<String> expected = expectedGroups(r.purpose);
        r.unexpectedGroups = new HashSet<>();
        // M1 (v4.2.1): sem finalidade conhecida não há "esperado" — nada é
        // marcado como incompatível (a regra de 6+ grupos continua abaixo).
        if (!"desconhecida".equals(r.purpose))
            for (String g : r.grantedGroups)
                if (!expected.contains(g) && HIGH_GROUPS.contains(g))
                    r.unexpectedGroups.add(g);
        boolean messaging = messagingPurpose(r.purpose);
        boolean automation = r.purpose.startsWith("acessibilidade")
                || r.purpose.startsWith("assistente")
                || r.purpose.startsWith("tela inicial");
        int sc = 0; List<String> why = new ArrayList<>();
        r.originScored = false;
        if (r.identityInconsistent) { sc += 25;
            why.add("identidade inconsistente: alega fabricante, nenhum certificado "
                    + "(atual/histórico) no conjunto de referência e instalador "
                    + "não é loja conhecida");
            if (r.platformSignedOutsideSystem)
                why.add("a assinatura é a de PLATAFORMA do aparelho — não prova "
                        + "fabricante e é incomum fora do sistema");
        } else if (r.platformSignedOutsideSystem) { sc += 25;
            why.add("assinado com o certificado de PLATAFORMA do aparelho, mas "
                    + "instalado fora do sistema — combinação incomum (chaves de "
                    + "plataforma vazadas já assinaram malware)"); }
        int accPts = 0, adminPts = 0, notifPts = 0, instPts = 0;
        if (accessibility.contains(r.pkg)) {
            if (automation) { accPts = 8;
                why.add("acessibilidade ativa — esperado para " + r.purpose + " (peso reduzido)"); }
            else { accPts = 30;
                why.add("acessibilidade ativa (lê a tela e toca por você)"); }
        }
        if (admins.contains(r.pkg)) { adminPts = 25;
            why.add("administrador do dispositivo (pode travar desinstalação)"); }
        if (notif.contains(r.pkg)) {
            if (messaging || automation) { notifPts = 6;
                why.add("lê notificações — comum em " + r.purpose + " (peso reduzido)"); }
            else { notifPts = 20; why.add("lê suas notificações"); }
        }
        sc += accPts + adminPts + notifPts;
        int overlayPoints = 0;
        if (overlayPkgs.contains(r.pkg)) {
            if (automation || r.purpose.startsWith("navegador")) { overlayPoints = 5;
                why.add("aparece sobre outros apps — comum em " + r.purpose); }
            else { overlayPoints = 15; why.add("aparece sobre outros apps"); }
            sc += overlayPoints;
        }
        if (installerPkgs.contains(r.pkg)) {
            if (KNOWN_STORES.contains(r.pkg)) { instPts = 3;
                why.add("pode instalar apps — é uma loja conhecida"); }
            else { instPts = 15; why.add("pode instalar outros apps"); }
            sc += instPts;
        }
        // F3 (v4.2.1): só sai do independente o que a Segurança deduz direto
        // (mesmo predicado de countUser/instaladores). Overlay não tem dedução
        // direta e fica no independente (v4.2).
        r.directDoorPoints = countsAsDirectDoor(r)
                ? accPts + adminPts + notifPts
                  + (KNOWN_STORES.contains(r.pkg) ? 0 : instPts)
                : 0;
        if (usagePkgs.contains(r.pkg)) {
            if (automation || r.purpose.startsWith("produtividade")) { sc += 6;
                why.add("vê uso de apps — comum em " + r.purpose); }
            else { sc += 15; why.add("vê quais apps você usa e por quanto tempo"); }
        }
        if (iconSuspicious(r)) { sc += 12;
            why.add("app de usuário com interface, mas sem ícone na tela inicial"); }
        else if (r.hiddenIcon)
            why.add("sem ícone na tela inicial — componente sem tela inicial "
                    + "esperada (não pontuou)");
        // Origem: sinal fraco — APK manual sozinho NÃO é malware. Origem
        // desconhecida só pontua combinada com outro sinal. F9 (v4.2.1):
        // componente só de serviços que enxerga todos os apps ou pede para
        // nunca ser pausado também conta como combinado (fonte Monotype, com
        // 0 serviços e 0 permissões, continua informativa). Regra genérica.
        boolean serviceOnlyRisk = r.serviceCount > 0
                && (r.requestedPerms.contains("android.permission.QUERY_ALL_PACKAGES")
                    || r.requestedPerms.contains(
                        "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS")
                    || r.bgLocation);
        boolean originCombined = r.activityCount > 0
                || !r.grantedGroups.isEmpty() || r.bgLocation
                || accessibility.contains(r.pkg) || admins.contains(r.pkg)
                || notif.contains(r.pkg) || overlayPkgs.contains(r.pkg)
                || installerPkgs.contains(r.pkg) || usagePkgs.contains(r.pkg)
                || r.identityInconsistent || r.platformSignedOutsideSystem
                || serviceOnlyRisk;
        if ("desconhecida".equals(r.originKind) && !r.systemFlag
                && originCombined) { sc += 10; r.originScored = true;
            why.add("origem de instalação desconhecida, combinada com "
                    + "interface/permissões/poderes/serviços"); }
        else if ("desconhecida".equals(r.originKind) && !r.systemFlag)
            why.add("origem de instalação desconhecida, sem outros sinais "
                    + "(componente sem interface/permissões) — não pontuou");
        else if ("manual (APK)".equals(r.originKind)) { sc += 6;
            why.add("instalado manualmente (APK) — confira se reconhece a fonte"); }
        else if ("outra loja conhecida".equals(r.originKind)) { sc += 2;
            why.add("veio de outra loja conhecida"); }
        else if ("não verificada".equals(r.originKind))
            why.add("origem não verificada (falha de leitura do instalador) — não pontuou");
        if (r.bgLocation) {
            if (r.purpose.startsWith("mapas") || messaging) { sc += 7;
                why.add("localização em segundo plano — plausível em " + r.purpose); }
            else { sc += 15;
                why.add("localização em segundo plano (o tempo todo)"); }
        }
        boolean sms = r.grantedGroups.contains("💬 SMS");
        boolean contacts = r.grantedGroups.contains("👥 Contatos");
        if (sms && contacts && !messaging
                && !r.purpose.startsWith("telefone")) { sc += 15;
            why.add("SMS + contatos juntos, sem finalidade que explique"); }
        else if (sms && !messaging && !r.purpose.startsWith("telefone")) { sc += 10;
            why.add("acesso a SMS sem finalidade que explique"); }
        if (r.grantedGroups.contains("📷 Câmera")
                && r.grantedGroups.contains("🎙️ Microfone")
                && !expected.contains("📷 Câmera")) { sc += 8;
            why.add("câmera + microfone sem finalidade que explique"); }
        // Permissões incompatíveis com a finalidade (substitui a regra "4+").
        if (!"desconhecida".equals(r.purpose) && !r.unexpectedGroups.isEmpty()) {
            int add = Math.min(18, r.unexpectedGroups.size() * 6);
            sc += add;
            why.add(r.unexpectedGroups.size()
                    + " permissão(ões) incompatível(is) com " + r.purpose
                    + ": " + joinGroups(r.unexpectedGroups));
        } else if ("desconhecida".equals(r.purpose) && r.sensitiveCount >= 6) {
            sc += 8;
            why.add(r.sensitiveCount
                    + " grupos sensíveis e finalidade não declarada");
        }
        if (r.requestedPerms.contains("android.permission.QUERY_ALL_PACKAGES")
                && !r.purpose.startsWith("produtividade")) { sc += 5;
            why.add("enxerga todos os apps instalados"); }
        if (r.requestedPerms.contains(
                "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS")) { sc += 3;
            why.add("pede para nunca ser pausado pela bateria"); }
        // F2 (v4.2.1): bônus de app recente só quando a parte INDEPENDENTE
        // (sem portas já deduzidas direto) chega a 25 — antes as portas
        // disparavam o bônus e ele caía no independente (dupla contagem).
        long ageDays = (System.currentTimeMillis() - r.firstInstall) / 86400000L;
        int indepBeforeAge = Math.max(0, sc - r.directDoorPoints);
        if (ageDays <= 30 && indepBeforeAge >= 25) { sc += 8;
            why.add("instalado há " + Math.max(0, ageDays) + " dia(s)"); }
        // Contexto de identidade: assinatura compatível não vira "espião" por permissão
        // elevada; pré-instalado de terceiro tem peso reduzido, não zerado.
        int independent = Math.max(0, sc - r.directDoorPoints);
        if (r.trustedVendor && !r.identityInconsistent) {
            if (sc > 9) why.add("assinatura compatível com referência de fabricante — "
                    + "sinais acima são esperados do componente oficial");
            sc = Math.min(sc, 9);
            independent = Math.min(independent, 9);
        } else if (r.systemFlag && !r.identityInconsistent) {
            if (sc > 0) why.add("pré-instalado de fábrica — peso reduzido, "
                    + "mas não é garantia de segurança");
            sc = sc / 2;
            independent = independent / 2;
        }
        r.independentScore = independent;
        r.spyScore = sc; r.spyReasons = why;
        r.riskCategory = sc >= 45 ? "Alto risco"
                : sc >= 25 ? "Suspeito"
                : sc >= 10 ? "Atenção" : "Informativo";
        r.recommendation = recommendationFor(r);
    }

    static String joinGroups(Set<String> groups) {
        StringBuilder sb = new StringBuilder();
        for (String g : GROUPS.keySet()) if (groups.contains(g)) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(g);
        }
        return sb.toString();
    }

    static String recommendationFor(AppRow r) {
        if ("Alto risco".equals(r.riskCategory))
            return "Confira agora: se não reconhecer, revogue acessibilidade/admin/"
                    + "notificações nas Configurações e considere desinstalar.";
        if ("Suspeito".equals(r.riskCategory))
            return "Confira se reconhece o app e se os poderes fazem sentido; "
                    + "revogue o que não fizer.";
        if ("Atenção".equals(r.riskCategory))
            return "Sem urgência: revise permissões quando puder.";
        if (!r.trackers.isEmpty())
            return "Rastreador é indicador de privacidade, não malware: "
                    + "avalie se vale manter o app.";
        return "Nenhuma ação necessária pelos sinais locais. "
                + "Isso não garante ausência de malware.";
    }

    String defaultAppLabel(String role) {
        try {
            if ("sms".equals(role))
                return android.provider.Telephony.Sms.getDefaultSmsPackage(this);
            if ("dialer".equals(role)) {
                android.telecom.TelecomManager tm = (android.telecom.TelecomManager)
                        getSystemService(Context.TELECOM_SERVICE);
                return tm != null ? tm.getDefaultDialerPackage() : null;
            }
            Intent i = null;
            if ("browser".equals(role))
                i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"));
            else if ("home".equals(role)) {
                i = new Intent(Intent.ACTION_MAIN);
                i.addCategory(Intent.CATEGORY_HOME);
            } else if ("assistant".equals(role))
                i = new Intent("android.intent.action.ASSIST");
            if (i != null) {
                android.content.pm.ResolveInfo ri = getPackageManager()
                        .resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
                if (ri != null && ri.activityInfo != null
                        && !"android".equals(ri.activityInfo.packageName))
                    return ri.activityInfo.packageName;
                return "(nenhum)";
            }
        } catch (Exception ignored) {}
        return null;
    }

    // ---------- navegação ----------

    void openIntent(Intent i, String fallbackAction) {
        try { startActivity(i); }
        catch (Exception e) {
            try { startActivity(new Intent(fallbackAction)); }
            catch (Exception e2) {
                Toast.makeText(this, "Não consegui abrir essa tela neste aparelho",
                        Toast.LENGTH_SHORT).show();
            }
        }
    }
    void openAppPermissions(String pkg) {
        Intent i = new Intent("android.intent.action.MANAGE_APP_PERMISSIONS");
        i.putExtra("android.intent.extra.PACKAGE_NAME", pkg);
        try { startActivity(i); }
        catch (Exception e) { openAppDetails(pkg); }
    }
    void openAppDetails(String pkg) {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + pkg));
        openIntent(i, Settings.ACTION_SETTINGS);
    }

    TextView appRowView(final AppRow r, String extra) {
        StringBuilder s = new StringBuilder("• ").append(r.label);
        if (r.sideload) s.append("  ⚠️ fora da Play Store");
        if (extra != null) s.append("\n   ").append(extra);
        s.append("\n   ").append(r.pkg);
        TextView t = tv(s.toString(), 14, TXT, false);
        t.setPadding(0, dp(8), 0, dp(8));
        t.setTag(r.pkg);
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showDetail(r.pkg); }
        });
        return t;
    }
    TextView pkgRowView(String pkg, Map<String, AppRow> byPkg, String tag) {
        AppRow r = byPkg.get(pkg);
        if (r == null) {
            TextView t = tv("• " + pkg + (tag != null ? "  " + tag : ""), 14, TXT, false);
            t.setPadding(0, dp(8), 0, dp(8));
            return t;
        }
        return appRowView(r, tag);
    }

    // ---------- auditoria + tela ----------

    LinearLayout newTabRoot(int tab, String title, String subtitle) {
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(20), dp(16), dp(28));
        sv.addView(c);
        tabScrolls[tab] = sv; tabRoots[tab] = c;
        if (title != null) {
            c.addView(tv(title, 24, TXT, true));
            if (subtitle != null) c.addView(tv(subtitle, 13, MUT, false));
        }
        return c;
    }

    // Cada coleta possui suas próprias listas. Depois da publicação, são somente leitura.
    static final class Audit {
        final long cutoff = System.currentTimeMillis() - 30L * 86400000L;
        boolean appsLoadFailed, accVerified, adminsVerified, notifVerified;
        int skippedPackages, appOpsFailures;
        List<AppRow> apps, userApps, overlay, installers, spyAlerts, spyAttention, sideloaded, unknownOrigin;
        Map<String, AppRow> byPkg;
        List<String> accessibility, notifListeners, admins;
        Set<String> overlayPkgs, installerPkgs, usagePkgs;
        Map<String, String> defaultPkgs;
        Map<String, Integer> trackerCompanyCount;
        int inconsistentApps, unverifiedOrigin;
        Boolean lockSecure, biometric, vpn;
        String patch, verifiedBoot, flashLocked, dnsMode, dnsHost;
        Integer patchMonths, adb, devOpts;
        ScoreResult sr;

        // Compare as entradas, não apenas as notas: uma troca de permissão pode
        // mudar o relatório mesmo quando a pontuação continua igual.
        private List<?> readings() {
            return Arrays.asList(appsLoadFailed, skippedPackages, appOpsFailures,
                    accVerified, adminsVerified, notifVerified, accessibility, admins,
                    notifListeners, overlayPkgs, installerPkgs, usagePkgs, defaultPkgs,
                    lockSecure, biometric, patch, patchMonths, adb, devOpts, verifiedBoot,
                    flashLocked, dnsMode, dnsHost, vpn);
        }

        private static List<?> inputs(AppRow r) {
            return Arrays.asList(r.pkg, r.label, r.installer, r.installerReadFailed,
                    r.systemFlag, r.updatedSystem, r.enabled, r.category, r.firstInstall,
                    r.activityCount, r.serviceCount, r.hiddenIcon, r.requestedPerms,
                    r.grantedPerms, r.trackers, r.signerHashes, r.signerHistoryHashes,
                    r.spyScore, r.spyReasons);
        }

        boolean sameReadings(Audit previous) {
            if (previous == null || !readings().equals(previous.readings())
                    || apps.size() != previous.apps.size()) return false;
            for (int i = 0; i < apps.size(); i++) {
                AppRow row = apps.get(i), old = previous.apps.get(i);
                if ((row.firstInstall >= cutoff) != (old.firstInstall >= previous.cutoff)
                        || !inputs(row).equals(inputs(old))) return false;
            }
            return true;
        }
    }

    private Audit collectAudit() {
        Audit result = new Audit();
        List<AppRow> apps = loadApps(result);
        Map<String, AppRow> byPkg = new HashMap<>();
        List<AppRow> userApps = new ArrayList<>();
        for (AppRow r : apps) {
            byPkg.put(r.pkg, r);
            if (!r.system && !r.pkg.equals(getPackageName())) userApps.add(r);
        }

        // Papéis padrão antes da pontuação (contexto de finalidade)
        Map<String, String> defaultPkgs = new HashMap<>();
        String[] roleKeys = {"sms", "dialer", "browser", "assistant", "home"};
        for (String role : roleKeys) {
            String holder = defaultAppLabel(role);
            if (holder != null && !"(nenhum)".equals(holder)) {
                defaultPkgs.put(role, holder);
                AppRow hr = byPkg.get(holder);
                if (hr != null) hr.defaultRoles.add(role);
            }
        }

        // Portas abertas — null = NÃO VERIFICADO, nunca "nenhum"
        List<String> accessibility = secureComponents(
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        boolean accVerified = accessibility != null;
        if (!accVerified) accessibility = new ArrayList<>();
        List<String> notifListeners = secureComponents("enabled_notification_listeners");
        boolean notifVerified = notifListeners != null;
        if (!notifVerified) notifListeners = new ArrayList<>();
        List<String> admins = new ArrayList<>();
        boolean adminsVerified = true;
        try {
            DevicePolicyManager dpm =
                    (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
            List<ComponentName> act = dpm.getActiveAdmins();
            if (act != null) for (ComponentName cn : act)
                if (!admins.contains(cn.getPackageName())) admins.add(cn.getPackageName());
        } catch (Exception e) { adminsVerified = false; }
        List<AppRow> overlay = new ArrayList<>(), installers = new ArrayList<>();
        Set<String> overlayPkgs = new HashSet<>(), installerPkgs = new HashSet<>();
        Set<String> usagePkgs = new HashSet<>();

        for (AppRow r : userApps) {
            checkCancelled();
            // F8: MODE_DEFAULT cai na permissão concedida (overlay/uso)
            if (Boolean.TRUE.equals(appOpAllowed(result, AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    r, "android.permission.SYSTEM_ALERT_WINDOW"))) {
                overlay.add(r); overlayPkgs.add(r.pkg); }
            if (Boolean.TRUE.equals(appOpAllowed(result,
                    "android:request_install_packages", r, null))) {
                installers.add(r); installerPkgs.add(r.pkg); }
            if (Boolean.TRUE.equals(appOpAllowed(result, AppOpsManager.OPSTR_GET_USAGE_STATS,
                    r, "android.permission.PACKAGE_USAGE_STATS")))
                usagePkgs.add(r.pkg);
        }

        // Risco contextual + trackers (privacidade, não malware)
        List<AppRow> spyAlerts = new ArrayList<>(), spyAttention = new ArrayList<>();
        int inconsistentApps = 0;
        Map<String, Integer> trackerCompanyCount = new HashMap<>();
        for (AppRow r : userApps) {
            checkCancelled();
            scoreSpy(r, accessibility, notifListeners, admins,
                    overlayPkgs, installerPkgs, usagePkgs);
            if ("Suspeito".equals(r.riskCategory)
                    || "Alto risco".equals(r.riskCategory)) spyAlerts.add(r);
            else if ("Atenção".equals(r.riskCategory)) spyAttention.add(r);
            if (r.identityInconsistent) inconsistentApps++;
            for (String t : r.trackers) {
                Integer n = trackerCompanyCount.get(t);
                trackerCompanyCount.put(t, n == null ? 1 : n + 1);
            }
        }
        Comparator<AppRow> byRisk = new Comparator<AppRow>() {
            public int compare(AppRow a, AppRow b) { return b.spyScore - a.spyScore; }
        };
        Collections.sort(spyAlerts, byRisk);
        Collections.sort(spyAttention, byRisk);

        // Saúde do aparelho — falha vira NÃO VERIFICADO
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        Boolean lockSecure = null;
        try { lockSecure = km.isDeviceSecure(); } catch (Exception ignored) {}
        Boolean biometric = null;
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                BiometricManager bm = (BiometricManager)
                        getSystemService(Context.BIOMETRIC_SERVICE);
                int res = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK);
                if (res == BiometricManager.BIOMETRIC_SUCCESS) biometric = Boolean.TRUE;
                else if (res == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED)
                    biometric = Boolean.FALSE;
            }
        } catch (Exception ignored) {}
        String patch = Build.VERSION.SECURITY_PATCH;
        Integer patchMonths = patchMonthsOld(patch);
        Integer adb = null, devOpts = null;
        try { adb = Settings.Global.getInt(getContentResolver(),
                Settings.Global.ADB_ENABLED); } catch (Exception ignored) {}
        try { devOpts = Settings.Global.getInt(getContentResolver(),
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED); }
        catch (Exception ignored) {}
        String verifiedBoot = systemProp("ro.boot.verifiedbootstate");
        String flashLocked = systemProp("ro.boot.flash.locked");
        String dnsMode = Settings.Global.getString(getContentResolver(), "private_dns_mode");
        String dnsHost = Settings.Global.getString(getContentResolver(), "private_dns_specifier");
        Boolean vpn = vpnActive();

        List<AppRow> sideloaded = new ArrayList<>(), unknownOrigin = new ArrayList<>();
        int unverifiedOrigin = 0, unknownScored = 0;
        for (AppRow r : userApps) {
            checkCancelled();
            if (r.sideload) sideloaded.add(r);
            if ("desconhecida".equals(r.originKind)) {
                unknownOrigin.add(r);
                if (r.originScored) unknownScored++;
            }
            if ("não verificada".equals(r.originKind)) unverifiedOrigin++;
        }

        // ----- Três indicadores v4.2 (fórmula documentada no README) -----
        // Segurança = 100 − portas do aparelho (bloqueio, patch, ADB,
        // acessibilidade, admin, notificações, instalador) − risco
        // contextual INDEPENDENTE (contextualDeduction: identidade, origem,
        // ícone, overlay, uso, permissões incompatíveis...). Identidade e
        // origem NÃO têm dedução direta: sem dupla penalização.
        // Confiabilidade:
        // % de verificações realmente medidas. Cobertura <60% = Sem nota;
        // 60–84% = nota provisória.
        int accUser = countUser(accessibility, byPkg);
        int adminUser = countUser(admins, byPkg);
        int notifUser = countUser(notifListeners, byPkg);
        int installersCounted = 0;
        for (AppRow r : installers)
            if (countsAsDirectDoor(r) && !KNOWN_STORES.contains(r.pkg)) installersCounted++;
        Boolean bootState = verifiedBoot != null ? "green".equals(verifiedBoot)
                : flashLocked != null ? "1".equals(flashLocked) : null;
        ScoreInput si = new ScoreInput();
        si.appsLoadFailed = result.appsLoadFailed; si.appsRead = apps.size();
        si.lockSecure = lockSecure; si.biometric = biometric; si.patchMonths = patchMonths;
        si.adb = adb; si.devOpts = devOpts; si.vpn = vpn; si.dnsMode = dnsMode;
        si.bootState = bootState;
        si.accVerified = accVerified; si.adminsVerified = adminsVerified;
        si.notifVerified = notifVerified;
        si.accUser = accUser; si.adminUser = adminUser; si.notifUser = notifUser;
        si.installersCounted = installersCounted; si.overlayCount = overlay.size();
        si.usageCount = usagePkgs.size(); si.appOpsFailures = result.appOpsFailures;
        si.unknownOrigin = unknownOrigin.size(); si.unknownScored = unknownScored;
        si.unverifiedOrigin = unverifiedOrigin;
        si.spyAlerts = spyAlerts.size(); si.spyAttention = spyAttention.size();
        si.userApps = userApps;
        ScoreResult sr = computeScores(si);
        result.accVerified = accVerified;
        result.adminsVerified = adminsVerified;
        result.notifVerified = notifVerified;
        result.apps = apps;
        result.userApps = userApps;
        result.overlay = overlay;
        result.installers = installers;
        result.spyAlerts = spyAlerts;
        result.spyAttention = spyAttention;
        result.sideloaded = sideloaded;
        result.unknownOrigin = unknownOrigin;
        result.byPkg = byPkg;
        result.accessibility = accessibility;
        result.notifListeners = notifListeners;
        result.admins = admins;
        result.overlayPkgs = overlayPkgs;
        result.installerPkgs = installerPkgs;
        result.usagePkgs = usagePkgs;
        result.defaultPkgs = defaultPkgs;
        result.trackerCompanyCount = trackerCompanyCount;
        result.inconsistentApps = inconsistentApps;
        result.unverifiedOrigin = unverifiedOrigin;
        result.lockSecure = lockSecure;
        result.biometric = biometric;
        result.vpn = vpn;
        result.patch = patch;
        result.verifiedBoot = verifiedBoot;
        result.flashLocked = flashLocked;
        result.dnsMode = dnsMode;
        result.dnsHost = dnsHost;
        result.patchMonths = patchMonths;
        result.adb = adb;
        result.devOpts = devOpts;
        result.sr = sr;
        return result;
    }

    private void buildUI(Audit data) {
        // Preserva rolagem de cada aba entre auditorias
        for (int i = 0; i < 4; i++)
            if (tabScrolls[i] != null) tabScrollY[i] = tabScrolls[i].getScrollY();
        newTabRoot(0, null, null);
        Arrays.fill(tabScrolls, 1, tabScrolls.length, null);
        Arrays.fill(tabRoots, 1, tabRoots.length, null);
        root = tabRoots[0];

        List<AppRow> apps = data.apps;
        userApps = data.userApps;
        List<AppRow> overlay = data.overlay;
        List<AppRow> installers = data.installers;
        List<AppRow> spyAlerts = data.spyAlerts;
        List<AppRow> spyAttention = data.spyAttention;
        List<AppRow> sideloaded = data.sideloaded;
        List<AppRow> unknownOrigin = data.unknownOrigin;
        byPkg = data.byPkg;
        accessibility = data.accessibility;
        notifListeners = data.notifListeners;
        admins = data.admins;
        overlayPkgs = data.overlayPkgs;
        installerPkgs = data.installerPkgs;
        usagePkgs = data.usagePkgs;
        Map<String, String> defaultPkgs = data.defaultPkgs;
        Map<String, Integer> trackerCompanyCount = data.trackerCompanyCount;
        int inconsistentApps = data.inconsistentApps;
        int unverifiedOrigin = data.unverifiedOrigin;
        Boolean lockSecure = data.lockSecure;
        Boolean biometric = data.biometric;
        Boolean vpn = data.vpn;
        String patch = data.patch;
        String verifiedBoot = data.verifiedBoot;
        String flashLocked = data.flashLocked;
        String dnsMode = data.dnsMode;
        String dnsHost = data.dnsHost;
        Integer patchMonths = data.patchMonths;
        Integer adb = data.adb;
        Integer devOpts = data.devOpts;
        ScoreResult sr = data.sr;
        int skippedPackages = data.skippedPackages;
        List<Check> checks = sr.checks;
        lastChecks = checks;
        int measured = sr.measured, totalChecks = sr.totalChecks, reliability = sr.reliability;
        boolean hasScore = sr.hasScore, provisional = sr.provisional;
        int security = sr.security, privacy = sr.privacy, contextual = sr.contextual;
        int appsWithTrackers = sr.appsWithTrackers;
        List<String> secDeductions = sr.secDeductions, privDeductions = sr.privDeductions;
        int score = security; // histórico/dashboard principal = Segurança
        String level = !hasScore ? "Sem nota"
                : (provisional ? "Nota provisória • " : "")
                + (security >= 80 ? "Segurança Alta"
                : security >= 50 ? "Segurança Média" : "Segurança Baixa");
        List<String> deductions = new ArrayList<>();
        deductions.addAll(secDeductions);
        deductions.addAll(privDeductions);

        // Histórico local (só neste aparelho): data|segurança|privacidade|confiabilidade
        SharedPreferences prefs = getSharedPreferences("auditorias", MODE_PRIVATE);
        String prev = prefs.getString("ultima", null);
        String today = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("pt-BR"))
                .format(new Date());
        String hist = prefs.getString("historico", "");
        if (hasScore) {
            String entry = today + "|" + security + "|" + privacy + "|" + reliability;
            if (!hist.startsWith(entry)) {
                hist = entry + (hist.isEmpty() ? "" : "\n" + hist);
                String[] lines = hist.split("\n");
                StringBuilder keep = new StringBuilder();
                for (int i = 0; i < Math.min(10, lines.length); i++) {
                    if (i > 0) keep.append("\n");
                    keep.append(lines[i]);
                }
                hist = keep.toString();
                prefs.edit().putString("historico", hist)
                        .putString("ultima", today + " — Segurança " + security
                                + "/100, Privacidade " + privacy + "/100").apply();
            }
        }

        // ----- Cabeçalho + três indicadores -----
        root.addView(tv("Guardião do Aparelho", 26, TXT, true));
        root.addView(tv("v" + VERSION + " • Auditoria de privacidade 100% offline — sem permissão de internet, "
                + "nada sai do aparelho.", 13, MUT, false));

        LinearLayout scoreCard = card();
        scoreCard.addView(tv("Segurança", 13, MUT, true));
        scoreCard.addView(tv(hasScore ? security + "/100" : "Sem nota", 40,
                security >= 80 ? ACC : security >= 50 ? WARN : BAD, true));
        scoreCard.addView(tv(level, 15, TXT, true));
        scoreCard.addView(tv("Privacidade: " + (hasScore ? privacy + "/100" : "Sem nota")
                + "  •  Confiabilidade da auditoria: " + reliability + "% ("
                + measured + " de " + totalChecks + " verificações medidas)",
                14, TXT, false));
        if (secDeductions.isEmpty() && hasScore)
            scoreCard.addView(tv("Nenhuma dedução de segurança nesta auditoria. 🎉",
                    13, MUT, false));
        for (String d : secDeductions) scoreCard.addView(tv("• " + d, 13, WARN, false));
        if (!privDeductions.isEmpty()) {
            scoreCard.addView(tv("Privacidade:", 13, MUT, true));
            for (String d : privDeductions)
                scoreCard.addView(tv("• " + d, 13, BLUE, false));
        }
        for (Check c : checks) if (!c.verified())
            scoreCard.addView(tv("❔ NÃO VERIFICADO: " + c.name + " — " + c.detail
                    + " (não conta como seguro)", 13, MUT, false));
        if (prev != null)
            scoreCard.addView(tv("Auditoria anterior: " + prev, 12, MUT, false));
        LinearLayout btnRow = new LinearLayout(this);
        Button refresh = btn("Auditar de novo");
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { requestAudit(true); }
        });
        btnRow.addView(refresh);
        Button share = btnSecondary("Compartilhar .txt");
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { shareReportTxt(); }
        });
        btnRow.addView(share);
        scoreCard.addView(btnRow);
        LinearLayout btnRow2 = new LinearLayout(this);
        Button saveTxt = btnSecondary("Salvar relatório .txt");
        saveTxt.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TITLE, reportFileName);
                pendingExport = reportText;
                pendingFile = reportFileName;
                try { startActivityForResult(i, 4101); }
                catch (Exception e) {
                    pendingExport = pendingFile = null;
                    Toast.makeText(MainActivity.this,
                            "Não consegui abrir o seletor de arquivos",
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        btnRow2.addView(saveTxt);
        Button shareText = btnSecondary("Compartilhar texto");
        shareText.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, reportText);
                startActivity(Intent.createChooser(i, "Compartilhar relatório"));
            }
        });
        btnRow2.addView(shareText);
        scoreCard.addView(btnRow2);
        scoreCard.addView(tv("Relatório completo .txt gerado a cada auditoria "
                + "(todos os apps, motivos e fórmulas) para compartilhar e "
                + "investigar bugs. Nada sai do aparelho sem você tocar.",
                12, MUT, false));

        // ----- Dashboard: resumos clicáveis -----
        // F12: todas as portas abertas (mesma contagem dos cartões da aba Aparelho)
        int doorsActive = accessibility.size() + admins.size() + notifListeners.size()
                + overlay.size() + installers.size();
        LinearLayout tileRow1 = new LinearLayout(this);
        tileRow1.setOrientation(LinearLayout.HORIZONTAL);
        tileRow1.addView(tile("Suspeito / alto risco", String.valueOf(spyAlerts.size()),
                spyAlerts.isEmpty() ? ACC : BAD, 1));
        tileRow1.addView(tile("Apps com rastreador",
                appsWithTrackers + "/" + userApps.size(),
                appsWithTrackers == 0 ? ACC : WARN, 1));
        root.addView(tileRow1);
        LinearLayout tileRow2 = new LinearLayout(this);
        tileRow2.setOrientation(LinearLayout.HORIZONTAL);
        tileRow2.addView(tile("Portas abertas", String.valueOf(doorsActive),
                doorsActive == 0 ? ACC : WARN, 3));
        tileRow2.addView(tile("Fora da Play Store", String.valueOf(sideloaded.size()),
                sideloaded.isEmpty() ? ACC : WARN, 2));
        root.addView(tileRow2);
        LinearLayout tileRow3 = new LinearLayout(this);
        tileRow3.setOrientation(LinearLayout.HORIZONTAL);
        tileRow3.addView(tile("Patch de segurança",
                patchMonths == null ? "Sem nota" : patchMonths + " mês(es)",
                patchMonths == null ? MUT : patchMonths <= 3 ? ACC : WARN, 3));
        tileRow3.addView(tile("Bloqueio de tela",
                lockSecure == null ? "Sem nota" : lockSecure ? "Ativo" : "Inativo",
                lockSecure == null ? MUT : lockSecure ? ACC : BAD, 3));
        root.addView(tileRow3);
        if (!spyAlerts.isEmpty()) {
            LinearLayout alertCard = card();
            alertCard.addView(tv("Alerta: " + spyAlerts.size()
                    + " app(s) suspeito(s)/alto risco. Toque para ver em Ameaças.",
                    14, BAD, true));
            alertCard.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { currentTab = 1; render(); }
            });
        }

        StringBuilder rep = new StringBuilder();
        rep.append("🛡️ Guardião do Aparelho v").append(VERSION).append(" — relatório completo da auditoria — ").append(today).append("\n");
        rep.append("Segurança: ").append(hasScore ? security + "/100" : "Sem nota")
           .append(" • Privacidade: ").append(hasScore ? privacy + "/100" : "Sem nota")
           .append(" • Confiabilidade: ").append(reliability).append("% (")
           .append(measured).append("/").append(totalChecks).append(")\n");
        rep.append("Deduções de segurança:\n");
        for (String d : secDeductions) rep.append("• ").append(d).append("\n");
        rep.append("Deduções de privacidade (rastreador ≠ malware):\n");
        for (String d : privDeductions) rep.append("• ").append(d).append("\n");
        rep.append("Verificações:\n");
        for (Check c : checks) rep.append("• ").append(c.name).append(": ")
                .append(c.state).append(" — ").append(c.detail).append("\n");

        // O relatório é completo mesmo quando nenhuma das outras abas foi aberta.
        List<AppRow> riskList = new ArrayList<>();
        riskList.addAll(spyAlerts); riskList.addAll(spyAttention);
        for (AppRow r : riskList) {
            rep.append(r.riskCategory).append(": ").append(r.label)
               .append(" (").append(r.pkg).append(") risco ").append(r.spyScore)
               .append(" • ").append(r.classification)
               .append(" • origem ").append(r.originKind)
               .append(" • finalidade ").append(r.purpose)
               .append(" • permissões ").append(joinGroups(r.grantedGroups))
               .append(" • rastreadores ").append(r.trackers.size())
               .append("\n  Motivos:");
            for (String w : r.spyReasons) rep.append("\n   • ").append(w);
            rep.append("\n  Recomendação: ").append(r.recommendation).append("\n");
        }
        List<Map.Entry<String, Integer>> companies =
                new ArrayList<>(trackerCompanyCount.entrySet());
        Collections.sort(companies, new Comparator<Map.Entry<String, Integer>>() {
            public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                return b.getValue() - a.getValue();
            }
        });
        rep.append("Trackers: ").append(appsWithTrackers).append("/").append(userApps.size())
           .append(" apps com rastreador\n");
        for (Map.Entry<String, Integer> e : companies)
            rep.append("  ").append(e.getKey()).append(": ").append(e.getValue()).append("\n");
        String[][] roles = {
                {"sms", "💬 SMS padrão"}, {"dialer", "📞 Telefone padrão"},
                {"browser", "🌐 Navegador padrão"}, {"assistant", "🎙️ Assistente padrão"},
                {"home", "🏠 Tela inicial padrão"}};
        for (String[] role : roles) {
            String holder = defaultPkgs.get(role[0]);
            if (holder != null && !"(nenhum)".equals(holder))
                rep.append(role[1]).append(": ").append(holder).append("\n");
        }
        Map<String, List<AppRow>> groups = new LinkedHashMap<>();
        for (String group : GROUPS.keySet()) {
            final List<AppRow> inGroup = new ArrayList<>();
            for (AppRow r : userApps) if (r.grantedGroups.contains(group)) inGroup.add(r);
            Collections.sort(inGroup, new Comparator<AppRow>() {
                public int compare(AppRow a, AppRow b) {
                    return b.sensitiveCount - a.sensitiveCount;
                }
            });
            rep.append(group).append(": ").append(inGroup.size()).append(" app(s)\n");
            groups.put(group, inGroup);
        }
        rep.append("♿ Acessibilidade ativa: ").append(accessibility.size()).append("\n");
        rep.append("👑 Administradores do dispositivo: ").append(admins.size()).append("\n");
        rep.append("🔔 Ouvintes de notificação: ").append(notifListeners.size()).append("\n");
        rep.append("Overlay: ").append(overlay.size()).append(" app(s)\n");
        rep.append("Instalar apps: ").append(installers.size()).append(" app(s)\n");
        String dnsText;
        if (dnsMode == null) dnsText = "Sem nota (aparelho não expôs)";
        else if ("hostname".equals(dnsMode))
            dnsText = "ligado em " + (dnsHost != null ? dnsHost : "(sem nome)");
        else if ("opportunistic".equals(dnsMode)) dnsText = "automático";
        else if ("off".equals(dnsMode)) dnsText = "desligado";
        else dnsText = dnsMode;
        rep.append("VPN: ").append(vpn == null ? "Sem nota" : vpn ? "ativa" : "nenhuma")
           .append(" • DNS privado: ").append(dnsText).append("\n");
        rep.append("Fora da Play Store: ").append(sideloaded.size()).append(" app(s)\n");
        rep.append("Patch: ").append(patch != null ? patch : "Sem nota")
           .append(" • Bloqueio: ").append(lockSecure == null ? "Sem nota" : lockSecure)
           .append(" • USB debug: ").append(adb == null ? "NÃO VERIFICADO"
                        : adb == 1 ? "ligada" : "desligada").append("\n");

        tabBuilders[1] = () -> {
            newTabRoot(1, "Ameaças", "Sinais de espião e rastreadores embutidos nos seus apps.");
            // ----- Alertas de espião -----
            root = tabRoots[1];
            section("Risco contextual dos apps",
                    "Informativo, Atenção, Suspeito e Alto risco — pela combinação de "
                    + "poderes, finalidade e identidade. Sinal não é prova de malware, "
                    + "e 'evidência confirmada' nunca é afirmada sem prova verificável.");
            LinearLayout spyCard = card();
            if (spyAlerts.isEmpty() && spyAttention.isEmpty())
                spyCard.addView(tv("Nenhum app não-sistema-puro acima de Informativo. ✅", 14, ACC, false));
            for (AppRow r : riskList) {
                StringBuilder why = new StringBuilder();
                for (String w : r.spyReasons) why.append("\n   • ").append(w);
                spyCard.addView(appRowView(r, r.riskCategory + " (" + r.spyScore
                        + ") • " + r.classification + " • origem: " + r.originKind
                        + why + "\n   → " + r.recommendation));
            }

            // ----- Teste de trackers -----
            section("Trackers das grandes empresas (privacidade)",
                    "Varredura offline das assinaturas de SDKs embutidas nos seus apps "
                    + "(sem internet: lido do manifesto de cada app, estilo Exodus). "
                    + "Presença = código da empresa dentro do app. Indicador de "
                    + "coleta de dados, não de malware.");
            LinearLayout trCard = card();
            trCard.addView(tv(appsWithTrackers + " de " + userApps.size()
                    + " apps não-sistema-puro (inclui sistema atualizado) têm pelo menos 1 rastreador embutido.", 15, TXT, true));
            if (companies.isEmpty())
                trCard.addView(tv("Nenhuma assinatura conhecida encontrada. ✅", 14, ACC, false));
            for (Map.Entry<String, Integer> e : companies)
                trCard.addView(tv("• " + e.getKey() + " — em " + e.getValue() + " app(s)",
                        14, TXT, false));
            List<AppRow> byTrackers = new ArrayList<>(userApps);
            Collections.sort(byTrackers, new Comparator<AppRow>() {
                public int compare(AppRow a, AppRow b) {
                    return b.trackers.size() - a.trackers.size();
                }
            });
            trCard.addView(tv("\nApps com mais rastreadores (toque para abrir):", 14, MUT, true));
            int shown = 0;
            for (AppRow r : byTrackers) {
                if (r.trackers.isEmpty() || shown >= 10) break;
                StringBuilder names = new StringBuilder();
                for (String t : r.trackers) {
                    if (names.length() > 0) names.append(", ");
                    names.append(t);
                }
                trCard.addView(appRowView(r, r.trackers.size() + " rastreador(es): " + names));
                shown++;
            }
            trCard.addView(tv("Limite honesto: assinatura conhecida detecta SDK embutido; "
                    + "rastreador próprio ou ofuscado pode não aparecer. Sem nota ≠ limpo.",
                    12, MUT, false));
        };

        tabBuilders[2] = () -> {
            newTabRoot(2, "Apps", "Quem tem acesso ao quê, apps fora da loja e instalações recentes.");
            // ----- Quem tem acesso ao quê -----
            root = tabRoots[2];
            addAppSearch();
            section("Quem tem acesso ao quê",
                    "Apps não-sistema-puro (inclui sistema atualizado) com permissão sensível concedida. Toque num grupo para abrir; "
                    + "toque num app para ir direto às permissões dele.");
            for (String group : GROUPS.keySet()) {
                List<AppRow> inGroup = groups.get(group);
                LinearLayout c = card();
                final LinearLayout body = new LinearLayout(this);
                body.setOrientation(LinearLayout.VERTICAL);
                final boolean open0 = expandedGroups.contains(group);
                body.setVisibility(open0 ? View.VISIBLE : View.GONE);
                final TextView head = tv(group + " — " + inGroup.size() + " app(s)  "
                        + (open0 ? "▾" : "▸"), 16, TXT, true);
                final String groupName = group;
                final int groupCount = inGroup.size();
                head.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        boolean open = body.getVisibility() != View.VISIBLE;
                        body.setVisibility(open ? View.VISIBLE : View.GONE);
                        if (open && body.getChildCount() == 0) fillPermissionGroup(body, groupName, inGroup);
                        if (open) expandedGroups.add(groupName);
                        else expandedGroups.remove(groupName);
                        head.setText(groupName + " — " + groupCount + " app(s)  "
                                + (open ? "▾" : "▸"));
                    }
                });
                c.addView(head);
                if (open0) fillPermissionGroup(body, group, inGroup);
                c.addView(body);
            }

            // ----- Fora da loja / recentes -----
            root = tabRoots[2];
            section("Apps fora da Play Store",
                    "Instalados por outro caminho (APK, outra loja). É onde mora app modificado — "
                    + "confira se você reconhece todos.");
            LinearLayout sideCard = card();
            if (sideloaded.isEmpty())
                sideCard.addView(tv("Nenhum. Todos os seus apps vieram da Play Store. ✅",
                        14, TXT, false));
            for (AppRow r : sideloaded)
                sideCard.addView(appRowView(r, "instalador: "
                        + (r.installer == null ? "desconhecido" : labelOf(r.installer, byPkg)
                           + " (" + r.installer + ")")));

            long cutoff = data.cutoff;
            List<AppRow> recent = new ArrayList<>();
            for (AppRow r : userApps) if (r.firstInstall >= cutoff) recent.add(r);
            Collections.sort(recent, new Comparator<AppRow>() {
                public int compare(AppRow a, AppRow b) {
                    return Long.compare(b.firstInstall, a.firstInstall);
                }
            });
            section("Instalados nos últimos 30 dias", null);
            LinearLayout recentCard = card();
            if (recent.isEmpty())
                recentCard.addView(tv("Nenhum app novo no último mês.", 14, TXT, false));
            SimpleDateFormat df = new SimpleDateFormat("dd/MM/yyyy",
                    Locale.forLanguageTag("pt-BR"));
            for (AppRow r : recent)
                recentCard.addView(appRowView(r, "instalado em "
                        + df.format(new Date(r.firstInstall))));
        };

        tabBuilders[3] = () -> {
            newTabRoot(3, "Aparelho", "Portas abertas, apps padrão e saúde do aparelho.");
            // ----- Apps padrão -----
            root = tabRoots[3];
            section("Apps padrão do aparelho",
                    "Quem lê suas mensagens e ligações por padrão. Confira se reconhece.");
            LinearLayout defCard = card();
            for (String[] role : roles) {
                String holder = defaultPkgs.get(role[0]);
                defCard.addView(tv(role[1] + ": " + (holder == null ? "Sem nota"
                        : "(nenhum)".equals(holder) ? "(nenhum)"
                        : labelOf(holder, byPkg) + " (" + holder + ")"), 14, TXT, false));
            }
            defCard.addView(openBtn("Abrir apps padrão",
                    Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));

            // ----- Portas abertas -----
            root = tabRoots[3];
            section("Portas abertas",
                    "Poderes especiais que quase ninguém confere. Confira se você reconhece cada um.");
            doorCard("♿ Acessibilidade ativa",
                    "Pode ler a tela e tocar por você — caminho clássico de app espião.",
                    accessibility, byPkg, Settings.ACTION_ACCESSIBILITY_SETTINGS);
            doorCard("👑 Administradores do dispositivo",
                    "Podem impedir desinstalação e apagar o aparelho.",
                    admins, byPkg, "android.settings.DEVICE_ADMIN_SETTINGS");
            doorCard("🔔 Ouvintes de notificação",
                    "Leem suas notificações, inclusive códigos de banco.",
                    notifListeners, byPkg, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);

            LinearLayout overlayCard = card();
            overlayCard.addView(tv("🪟 Aparecer sobre outros apps — " + overlay.size()
                    + " app(s)", 16, TXT, true));
            overlayCard.addView(tv("Overlay pode desenhar telas falsas por cima de outros apps.",
                    13, MUT, false));
            for (AppRow r : overlay) overlayCard.addView(appRowView(r, null));
            overlayCard.addView(openBtn("Abrir configurações de overlay",
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION));

            LinearLayout installCard = card();
            installCard.addView(tv("📦 Podem instalar outros apps — " + installers.size()
                    + " app(s)", 16, TXT, true));
            installCard.addView(tv("Fontes desconhecidas liberadas por app.", 13, MUT, false));
            for (AppRow r : installers) installCard.addView(appRowView(r, null));
            installCard.addView(openBtn("Abrir configurações de instalação",
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES));

            LinearLayout netCard = card();
            netCard.addView(tv("🌐 VPN e DNS privado", 16, TXT, true));
            netCard.addView(tv("VPN: " + (vpn == null ? "Sem nota (não consegui medir)"
                    : vpn ? "ativa (interface de túnel detectada)" : "nenhuma detectada"),
                    14, TXT, false));
            netCard.addView(tv("DNS privado: " + dnsText, 14, TXT, false));
            netCard.addView(openBtn("Abrir DNS privado",
                    "android.settings.PRIVATE_DNS_SETTINGS"));
            // ----- Saúde do aparelho / checklist -----
            root = tabRoots[3];
            section("Saúde do aparelho",
                    "Checklist com atalho direto pra tela certa das configurações.");
            LinearLayout health = card();
            checkRow(health, lockSecure == null ? null : lockSecure,
                    "Bloqueio de tela seguro (PIN, padrão ou senha)",
                    lockSecure == null ? "Sem nota" : lockSecure ? "ativo" : "NÃO ativo",
                    Settings.ACTION_SECURITY_SETTINGS);
            checkRow(health, biometric,
                    "Biometria cadastrada (digital ou rosto)",
                    biometric == null ? "Sem nota" : biometric ? "cadastrada" : "não cadastrada",
                    Settings.ACTION_SECURITY_SETTINGS);
            checkRow(health, patchMonths == null ? null : patchMonths <= 3,
                    "Patch de segurança: " + (patch != null ? patch : "Sem nota"),
                    patchMonths == null ? "Sem nota"
                            : patchMonths == 0 ? "deste mês"
                            : "há " + patchMonths + (patchMonths == 1 ? " mês" : " meses"),
                    Settings.ACTION_DEVICE_INFO_SETTINGS);
            checkRow(health, adb == null ? null : adb == 0, "Depuração USB",
                    adb == null ? "NÃO VERIFICADO" : adb == 1 ? "LIGADA" : "desligada",
                    Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
            checkRow(health, devOpts == null ? null : devOpts == 0, "Opções de desenvolvedor",
                    devOpts == null ? "NÃO VERIFICADO" : devOpts == 1 ? "ligadas" : "desligadas",
                    Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
            Boolean bootOk = null;
            if (verifiedBoot != null) bootOk = "green".equals(verifiedBoot);
            else if (flashLocked != null) bootOk = "1".equals(flashLocked);
            checkRow(health, bootOk, "Boot verificado / bootloader travado",
                    bootOk == null ? "Sem nota (aparelho não expôs)"
                            : bootOk ? "verificado" : "ATENÇÃO: " + verifiedBoot,
                    Settings.ACTION_DEVICE_INFO_SETTINGS);
        };

        root = tabRoots[0];
        if (!hist.isEmpty()) {
            section("Histórico dos indicadores", "Últimas auditorias neste aparelho (local).");
            LinearLayout histCard = card();
            fillHistory(histCard, hist);
        }

        root.addView(tv("\nComo funciona: Segurança e Privacidade começam em 100 e "
                + "cada problema medido desconta o valor mostrado, com teto por item "
                + "e sem penalizar duas vezes o mesmo comportamento. Confiabilidade é "
                + "o % de verificações medidas: abaixo de 60% fica “Sem nota”, e "
                + "falha de leitura aparece como NÃO VERIFICADO, nunca como seguro. "
                + "Rastreador é privacidade, não malware. Nenhum dado sai daqui: "
                + "sem internet, sem conta, sem coleta. Ausência de sinais não "
                + "garante ausência de malware.", 12, MUT, false));
        // ----- Apêndice completo .txt (descoberta de bugs) -----
        rep.append("\n===== RELATÓRIO COMPLETO .TXT (v").append(VERSION).append(") =====\n");
        rep.append("Gerado localmente, 100% offline, sem permissão INTERNET.\n");
        rep.append("Aparelho: ").append(Build.MANUFACTURER).append(" ")
           .append(Build.MODEL).append(" • Android ").append(Build.VERSION.RELEASE)
           .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")")
           .append(" • Patch: ").append(patch != null ? patch : "NÃO VERIFICADO")
           .append("\n");
        rep.append("Indicadores: Segurança=").append(hasScore ? security : -1)
           .append(" Privacidade=").append(hasScore ? privacy : -1)
           .append(" Confiabilidade=").append(reliability).append("% (")
           .append(measured).append("/").append(totalChecks).append(")")
           .append(hasScore ? (provisional ? " [provisória]" : "") : " [Sem nota]")
           .append("\n");
        rep.append("Fórmula Segurança v" + VERSION + ": 100 − bloqueio(25) − biometria(10) "
                + "− patch(5/10/20) − ADB(10) − dev(5) − acessibilidade"
                + "(min(12,6×n)) − admin(min(10,10×n)) − notificações"
                + "(min(8,4×n)) − instalador(min(10,5×n)) − risco contextual "
                + "independente(min(16, 8×altoIndep + 4×suspeitoIndep + "
                + "1×atençãoIndep)). Portas (acessibilidade/admin/notificações/"
                + "instalador) deduzem direto só fora de sistema puro e de "
                + "assinatura compatível (ou com identidade inconsistente) e então "
                + "saem do independente; porta não deduzida direto fica no "
                + "independente — nada conta duas vezes nem some. Identidade/"
                + "origem/overlay/plataforma fora do sistema só no independente. "
                + "Bônus de app recente (+8) só com parte independente ≥25. "
                + "Origem desconhecida só pontua combinada com outro sinal. "
                + "Certificado compartilhado e de plataforma não provam fabricante; "
                + "fora do sistema e de loja conhecida só a âncora offline Google "
                + "(certificados embutidos) dá confiança. Piso 0.\n");
        rep.append("Fórmula Privacidade v" + VERSION + ": 100 − rastreadores(5/10/15 "
                + "por % de apps) − 5+ empresas(min(10,2×n)) − ID de publicidade"
                + "(min(5,n)) − localização em 2º plano sem finalidade(min(9,3×n); "
                + "mapas e mensagens/SMS padrão excluídos) − 2+ permissões "
                + "incompatíveis(min(10,2×n); exclui finalidade desconhecida e "
                + "componente de plataforma com assinatura compatível). Piso 0.\n");
        rep.append("Categorias de risco: Informativo <10, Atenção 10–24, "
                + "Suspeito 25–44, Alto risco ≥45. Evidência confirmada: "
                + "nunca atribuída offline.\n");
        rep.append("Contagens: apps lidos=").append(apps.size())
           .append(" apps não-sistema-puro=").append(userApps.size())
           .append(" suspeito/alto=").append(spyAlerts.size())
           .append(" atenção=").append(spyAttention.size())
           .append(" identidade inconsistente=").append(inconsistentApps)
           .append(" origem desconhecida=").append(unknownOrigin.size())
           .append(" origem não verificada=").append(unverifiedOrigin)
           .append(" fora da Play Store=").append(sideloaded.size())
           .append(" com rastreador=").append(appsWithTrackers)
           .append("\n");
        rep.append("Portas: acessibilidade=").append(accessibility)
           .append(" notificações=").append(notifListeners)
           .append(" admins=").append(admins)
           .append(" overlay=").append(overlayPkgs)
           .append(" instaladores=").append(installerPkgs)
           .append(" uso=").append(usagePkgs).append("\n");
        // ----- Transparência v4.2: escopo, contados e excluídos -----
        int pureSystem = 0, updatedSystemCount = 0;
        for (AppRow r : apps) {
            if (r.system) pureSystem++;
            else if (r.updatedSystem) updatedSystemCount++;
        }
        rep.append("\n----- ESCOPO DA LEITURA -----\n")
           .append("Perfil principal apenas (sem perfil de trabalho). "
                   + "Pacotes desinstalados com dados retidos não são "
                   + "incluídos. Pacotes ignorados por falha de leitura "
                   + "(applicationInfo nulo): ").append(skippedPackages)
           .append("\nComposição: sistema puro=").append(pureSystem)
           .append(" sistema atualizado=").append(updatedSystemCount)
           .append(" não-sistema-puro (\"apps do usuário\" nas contagens, "
                   + "sem o próprio Guardião)=").append(userApps.size())
           .append("\nOrigem desconhecida (instalador não registrado, "
                   + "sem falha de leitura) ≠ origem não verificada "
                   + "(falha ao ler o instalador; afeta a confiabilidade, "
                   + "não pontua).\n");
        rep.append("\n----- DETALHE DAS DEDUÇÕES (contados × excluídos) -----\n");
        rep.append("Deduções de Segurança aplicadas: ").append(secDeductions).append("\n");
        rep.append("Deduções de Privacidade aplicadas: ").append(privDeductions).append("\n");
        // Portas: quem contou e quem foi excluído (e por quê)
        String[][] doorLists = {
                {"Acessibilidade", null}, {"Administradores", null},
                {"Ouvintes de notificação", null}};
        List<List<String>> doorPkgs = new ArrayList<>();
        doorPkgs.add(accessibility); doorPkgs.add(admins); doorPkgs.add(notifListeners);
        for (int i = 0; i < doorLists.length; i++) {
            rep.append(doorLists[i][0]).append(" — contados:");
            boolean any = false;
            for (String pkg : doorPkgs.get(i)) {
                AppRow r = byPkg.get(pkg);
                if (pkg.equals(getPackageName())) continue;
                if (r != null && !countsAsDirectDoor(r)) continue;
                rep.append(" ").append(pkg); any = true;
            }
            if (!any) rep.append(" nenhum");
            rep.append(" | excluídos (assinatura compatível/sistema puro):");
            any = false;
            for (String pkg : doorPkgs.get(i)) {
                AppRow r = byPkg.get(pkg);
                if (r != null && !countsAsDirectDoor(r)) {
                    rep.append(" ").append(pkg)
                       .append(" (").append(r.classification).append(")");
                    any = true;
                }
            }
            if (!any) rep.append(" nenhum");
            rep.append("\n");
        }
        rep.append("Instaladores — contados:");
        boolean anyInst = false;
        for (AppRow r : installers)
            if (countsAsDirectDoor(r) && !KNOWN_STORES.contains(r.pkg)) {
                rep.append(" ").append(r.pkg); anyInst = true;
            }
        if (!anyInst) rep.append(" nenhum");
        rep.append(" | excluídos:");
        anyInst = false;
        for (AppRow r : installers)
            if (!countsAsDirectDoor(r) || KNOWN_STORES.contains(r.pkg)) {
                rep.append(" ").append(r.pkg).append(" (")
                   .append(KNOWN_STORES.contains(r.pkg)
                           ? "loja conhecida" : r.classification).append(")");
                anyInst = true;
            }
        if (!anyInst) rep.append(" nenhum");
        rep.append("\nOverlay (sem dedução direta; entra no risco "
                + "independente):");
        if (overlay.isEmpty()) rep.append(" nenhum");
        for (AppRow r : overlay)
            rep.append(" ").append(r.pkg)
               .append(" (independente=").append(r.independentScore).append(")");
        rep.append("\nRisco contextual independente — contribuintes "
                + "(alto=8, suspeito=4, atenção=1, teto 16; total=")
           .append(contextual).append("):");
        boolean anyCtx = false;
        for (AppRow r : userApps) {
            int c = r.independentScore >= 45 ? 8
                    : r.independentScore >= 25 ? 4
                    : r.independentScore >= 10 ? 1 : 0;
            if (c > 0) {
                rep.append(" ").append(r.pkg).append(" (+").append(c)
                   .append(", independente=").append(r.independentScore)
                   .append(")");
                anyCtx = true;
            }
        }
        if (!anyCtx) rep.append(" nenhum");
        rep.append("\nOrigem desconhecida (nominal):");
        if (unknownOrigin.isEmpty()) rep.append(" nenhuma");
        for (AppRow r : unknownOrigin)
            rep.append(" ").append(r.pkg)
               .append(" (score=").append(r.spyScore)
               .append(", atividades=").append(r.activityCount)
               .append(", permissões=").append(r.grantedGroups.size())
               .append(")");
        rep.append("\nOrigem não verificada por falha de leitura (nominal):");
        boolean anyUnv = false;
        for (AppRow r : userApps)
            if ("não verificada".equals(r.originKind)) {
                rep.append(" ").append(r.pkg); anyUnv = true;
            }
        if (!anyUnv) rep.append(" nenhuma");
        rep.append("\n");
        rep.append("\n----- TODOS OS APPS (").append(apps.size()).append(") -----\n");
        SimpleDateFormat dfFull = new SimpleDateFormat("yyyy-MM-dd",
                Locale.forLanguageTag("pt-BR"));
        for (AppRow r : apps) {
            rep.append("\n[").append(r.label).append("] ").append(r.pkg).append("\n");
            rep.append("  classificação=").append(r.classification)
               .append(" | origem=").append(r.originKind)
               .append(" | instalador=").append(r.installer == null
                       ? (r.installerReadFailed ? "NÃO VERIFICADO" : "nenhum")
                       : r.installer)
               .append(" | finalidade=").append(r.purpose).append("\n");
            rep.append("  flags: system=").append(r.systemFlag)
               .append(" updatedSystem=").append(r.updatedSystem)
               .append(" enabled=").append(r.enabled)
               .append(" hiddenIcon=").append(r.hiddenIcon)
               .append(" iconSuspicious=").append(iconSuspicious(r))
               .append(" activities=").append(r.activityCount)
               .append(" services=").append(r.serviceCount)
               .append(" instalado=").append(r.firstInstall > 0
                       ? dfFull.format(new Date(r.firstInstall)) : "?")
               .append("\n");
            rep.append("  identidade: inconsistente=").append(r.identityInconsistent)
               .append(" nãoVerificada=").append(r.identityUnverified)
               .append(" assinaturaCompativel=").append(r.trustedVendor)
               .append(" certificadosAtuais=").append(r.signerHashes)
               .append(" histórico=").append(r.signerHistoryHashes).append("\n");
            rep.append("  risco=").append(r.riskCategory)
               .append(" score=").append(r.spyScore)
               .append(" independente=").append(r.independentScore)
               .append(" portasDiretas=").append(r.directDoorPoints)
               .append(" recomendação=").append(r.recommendation).append("\n");
            rep.append("  permissões concedidas=").append(joinGroups(r.grantedGroups))
               .append(" | incompatíveis=").append(joinGroups(r.unexpectedGroups))
               .append(" | bgLocation=").append(r.bgLocation)
               .append(" preciseLocation=").append(r.preciseLocation).append("\n");
            rep.append("  rastreadores=").append(r.trackers).append("\n");
            rep.append("  motivos:");
            if (r.spyReasons.isEmpty()) rep.append(" nenhum sinal pontuado");
            for (String w : r.spyReasons) rep.append("\n   - ").append(w);
            rep.append("\n");
        }
        rep.append("\n----- LIMITES -----\n")
           .append("Assinatura prova quem assinou, não que o app é bom. "
                   + "Categoria/finalidade pode vir vazia. SDK sem componente "
                   + "no manifesto não aparece. Sem rede não há detecção "
                   + "comportamental; ausência de sinais não garante ausência "
                   + "de malware. Apps de sistema puro não são pontuados "
                   + "individualmente nem verificados no AppOps (score 0 no "
                   + "apêndice). Overlay/uso no modo padrão do AppOps usam a "
                   + "permissão concedida como reserva. Componente com "
                   + "assinatura compatível tem risco limitado a 9 e suas "
                   + "portas não deduzem direto. Âncoras offline cobrem só "
                   + "os certificados Google embutidos.\n");
        reportText = rep.toString();
        writeReportFile(today);
    }

    void writeReportFile(String today) {
        try {
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss",
                    Locale.forLanguageTag("pt-BR")).format(new Date());
            reportFileName = "guardiao-auditoria-" + stamp + ".txt";
            File dir = new File(getCacheDir(), "auditorias");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, reportFileName);
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(reportText.getBytes("UTF-8"));
            }
        } catch (Exception ignored) { /* compartilhar texto continua disponível */ }
    }

    void shareReportTxt() {
        try {
            Uri uri = Uri.parse("content://com.diego.guardiaoaparelho.reports/"
                    + reportFileName);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.putExtra(Intent.EXTRA_SUBJECT, "Guardião do Aparelho — relatório .txt");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(ClipData.newRawUri("relatório", uri));
            startActivity(Intent.createChooser(i, "Compartilhar relatório .txt"));
        } catch (Exception e) {
            Toast.makeText(this, "Não consegui compartilhar o .txt",
                    Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 4101) return;
        String export = pendingExport, file = pendingFile;
        pendingExport = pendingFile = null;
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            byte[] bytes = export != null ? export.getBytes("UTF-8")
                    : java.nio.file.Files.readAllBytes(new File(new File(getCacheDir(), "auditorias"), file).toPath());
            try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                if (out == null) throw new java.io.IOException();
                out.write(bytes);
            }
            Toast.makeText(this, "Relatório .txt salvo", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Não consegui salvar o .txt", Toast.LENGTH_SHORT).show();
        }
    }

    /** Conta só apps cujas portas deduzem direto (mesmo predicado do motor). */
    int countUser(List<String> pkgs, Map<String, AppRow> byPkg) {
        return countDirect(pkgs, byPkg, getPackageName());
    }

    static int countDirect(List<String> pkgs, Map<String, AppRow> byPkg, String selfPkg) {
        int n = 0;
        for (String p : pkgs) {
            if (p.equals(selfPkg)) continue;
            AppRow r = byPkg.get(p);
            if (r != null && !countsAsDirectDoor(r)) continue;
            n++; // inclui pacote não identificado (r == null): conservador
        }
        return n;
    }

    /**
     * F13 (v4.2.1): alternar o histórico redesenha só este cartão — não
     * refaz a auditoria nem grava nova entrada no SharedPreferences.
     */
    void fillHistory(final LinearLayout histCard, final String hist) {
        histCard.removeAllViews();
        String[] lines = hist.split("\n");
        int histShown = 0;
        for (String line : lines) {
            if (!histExpanded && histShown >= 3) break;
            histShown++;
            String[] parts = line.split("\\|");
            if (parts.length >= 2) {
                int v = 0; try { v = Integer.parseInt(parts[1]); } catch (Exception ignored) {}
                StringBuilder bar = new StringBuilder();
                for (int i = 0; i < v / 5; i++) bar.append("█");
                String extraHist = parts.length >= 4
                        ? "  Priv. " + parts[2] + "  Conf. " + parts[3] + "%" : "";
                histCard.addView(tv(parts[0] + "  Seg. " + v + "/100" + extraHist
                        + "  " + bar,
                        13, v >= 80 ? ACC : v >= 50 ? WARN : BAD, false));
            }
        }
        if (lines.length > 3) {
            Button more = btnSecondary(histExpanded ? "Ver menos" : "Ver histórico completo");
            more.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    histExpanded = !histExpanded;
                    fillHistory(histCard, hist);
                }
            });
            histCard.addView(more);
        }
    }

    Integer patchMonthsOld(String patch) {
        if (patch == null) return null;
        try {
            String[] parts = patch.split("-");
            int y = Integer.parseInt(parts[0]), m = Integer.parseInt(parts[1]);
            Calendar now = Calendar.getInstance();
            int months = (now.get(Calendar.YEAR) - y) * 12
                    + (now.get(Calendar.MONTH) + 1 - m);
            return Math.max(0, months);
        } catch (Exception e) { return null; }
    }

    Boolean vpnActive() {
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            if (ifs == null) return null;
            while (ifs.hasMoreElements()) {
                NetworkInterface ni = ifs.nextElement();
                String name = ni.getName();
                if (ni.isUp() && (name.startsWith("tun") || name.startsWith("ppp")
                        || name.startsWith("wg"))) return Boolean.TRUE;
            }
            return Boolean.FALSE;
        } catch (Exception e) { return null; }
    }

    Button openBtn(String label, final String action) {
        Button b = btn(label);
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openIntent(new Intent(action), Settings.ACTION_SETTINGS);
            }
        });
        return b;
    }

    void doorCard(String title, String desc, List<String> pkgs,
                  Map<String, AppRow> byPkg, String settingsAction) {
        LinearLayout c = card();
        c.addView(tv(title + " — " + pkgs.size(), 16, TXT, true));
        c.addView(tv(desc, 13, MUT, false));
        if (pkgs.isEmpty())
            c.addView(tv("Nenhum ativo. ✅", 14, TXT, false));
        for (String p : pkgs) {
            AppRow pr = byPkg.get(p);
            c.addView(pkgRowView(p, byPkg, pr == null ? "⚠️ não identificado"
                    : pr.trustedVendor ? "(" + pr.classification + ")"
                    : pr.systemFlag ? "(pré-instalado)" : "⚠️ app seu"));
        }
        c.addView(openBtn("Abrir nas configurações", settingsAction));
    }

    void checkRow(LinearLayout parent, Boolean ok, String label, String value,
                  final String action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        String icon = ok == null ? "❔" : ok ? "✅" : "⚠️";
        row.addView(tv(icon + " " + label, 15, TXT, true));
        row.addView(tv("   " + value + "  •  toque para abrir", 13,
                ok == null ? MUT : ok ? ACC : WARN, false));
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openIntent(new Intent(action), Settings.ACTION_SETTINGS);
            }
        });
        parent.addView(row);
    }

    // ---------- navegação inferior + ficha do app (Etapa 2) ----------

    LinearLayout tile(String label, String value, int valueColor, final int tab) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = round(CARD, 14);
        bg.setStroke(dp(1), LINE);
        t.setBackground(bg);
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(0, dp(10), dp(10), 0);
        t.setLayoutParams(lp);
        t.addView(tv(value, 22, valueColor, true));
        t.addView(tv(label, 12, MUT, false));
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { currentTab = tab; render(); }
        });
        return t;
    }

    private void fillPermissionGroup(LinearLayout body, String group, List<AppRow> inGroup) {
        if (inGroup.isEmpty())
            body.addView(tv("Nenhum app seu com essa permissão. ✅", 13, MUT, false));
        for (AppRow r : inGroup) {
            String extra = !r.unexpectedGroups.isEmpty()
                    ? "⚠️ incompatível com " + r.purpose + ": "
                      + joinGroups(r.unexpectedGroups)
                    : r.sensitiveCount > 0
                      ? r.sensitiveCount + " grupo(s) sensível(is), "
                        + "compatível(is) com " + r.purpose : null;
            if (r.bgLocation) extra = (extra == null ? "" : extra + "\n   ")
                    + "📍 localização em segundo plano (o tempo todo)";
            else if (r.preciseLocation && group.startsWith("📍"))
                extra = (extra == null ? "" : extra + "\n   ")
                        + "📍 localização precisa (GPS)";
            body.addView(appRowView(r, extra));
        }
    }

    void addAppSearch() {
        final EditText search = new EditText(this);
        search.setHint("Buscar app por nome ou pacote");
        search.setTextColor(TXT);
        search.setHintTextColor(MUT);
        search.setTextSize(14);
        GradientDrawable bg = round(CARD, 12);
        bg.setStroke(dp(1), LINE);
        search.setBackground(bg);
        search.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(14), 0, 0);
        search.setLayoutParams(lp);
        root.addView(search);
        final LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        root.addView(results);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) {
                results.removeAllViews();
                searchText = e.toString();
                String q = searchText.trim().toLowerCase(Locale.ROOT);
                if (q.length() < 2) return;
                LinearLayout c = new LinearLayout(MainActivity.this);
                c.setOrientation(LinearLayout.VERTICAL);
                GradientDrawable g = round(CARD, 14);
                g.setStroke(dp(1), LINE);
                c.setBackground(g);
                c.setPadding(dp(14), dp(12), dp(14), dp(12));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.setMargins(0, dp(10), 0, 0);
                c.setLayoutParams(clp);
                int shown = 0;
                for (AppRow r : userApps) {
                    if (shown >= 30) break;
                    if (r.label.toLowerCase(Locale.ROOT).contains(q)
                            || r.pkg.toLowerCase(Locale.ROOT).contains(q)) {
                        c.addView(appRowView(r, r.sensitiveCount
                                + " permissão(ões) sensível(is) • " + r.trackers.size()
                                + " rastreador(es)"));
                        shown++;
                    }
                }
                if (shown == 0)
                    c.addView(tv("Nenhum app encontrado.", 13, MUT, false));
                results.addView(c);
            }
        });
        if (!searchText.isEmpty()) search.setText(searchText);
    }

    void showDetail(String pkg) {
        detailPackage = pkg;
        detailOpen = true;
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(BG);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(20), dp(16), dp(28));
        sv.addView(c);
        root = c;
        AppRow r = byPkg.get(pkg);
        Button back = btnSecondary("← Voltar");
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { detailOpen = false; render(); }
        });
        c.addView(back);
        if (r == null) {
            c.addView(tv(pkg, 20, TXT, true));
            c.addView(tv("Sem dados deste app na auditoria.", 13, MUT, false));
        } else {
            c.addView(tv(r.label, 24, TXT, true));
            c.addView(tv(r.pkg, 13, MUT, false));
            LinearLayout info = card();
            SimpleDateFormat df = new SimpleDateFormat("dd/MM/yyyy",
                    Locale.forLanguageTag("pt-BR"));
            info.addView(tv("Instalado em: " + df.format(new Date(r.firstInstall)), 14, TXT, false));
            info.addView(tv("Instalador: " + (r.installer == null
                    ? (r.installerReadFailed ? "NÃO VERIFICADO (falha de leitura)"
                       : "desconhecido")
                    : labelOf(r.installer, byPkg) + " (" + r.installer + ")"), 14, TXT, false));
            info.addView(tv("Classificação: " + r.classification, 14, TXT, false));
            info.addView(tv("Origem: " + r.originKind, 14, TXT, false));
            info.addView(tv("Finalidade aparente: " + r.purpose, 14, TXT, false));
            info.addView(tv("Assinatura (SHA-256, início): "
                    + (r.signerHash == null ? "NÃO VERIFICADO" : r.signerHash),
                    13, MUT, false));
            if (r.identityInconsistent)
                info.addView(tv("⚠️ Identidade inconsistente com o fabricante alegado",
                        14, BAD, true));
            if (r.sideload) info.addView(tv("Fora da Play Store", 14, WARN, true));
            if (iconSuspicious(r))
                info.addView(tv("App com interface, mas sem ícone na tela inicial",
                        14, WARN, true));
            else if (r.hiddenIcon)
                info.addView(tv("Sem ícone na tela inicial — componente sem tela "
                        + "inicial esperada (não pontuou)", 14, MUT, false));
            if (r.identityUnverified)
                info.addView(tv("Identidade não verificada pela referência "
                        + "(assinatura própria/desconhecida ≠ fraude)",
                        14, MUT, false));
            LinearLayout spy = card();
            spy.addView(tv("Risco contextual: " + r.riskCategory
                    + " (" + r.spyScore + ")", 16,
                    "Alto risco".equals(r.riskCategory) ? BAD
                    : "Suspeito".equals(r.riskCategory) ? WARN : TXT, true));
            if (r.spyReasons.isEmpty())
                spy.addView(tv("Nenhum sinal combinado.", 13, MUT, false));
            for (String w : r.spyReasons) spy.addView(tv("• " + w, 13, WARN, false));
            spy.addView(tv("Recomendação: " + r.recommendation, 13, TXT, false));
            spy.addView(tv("Sinal não é prova de malware — é motivo para conferir. "
                    + "Sem evidência verificável, nunca afirmamos 'espião confirmado'.",
                    12, MUT, false));
            LinearLayout tr = card();
            tr.addView(tv("Rastreadores embutidos: " + r.trackers.size(), 16, TXT, true));
            if (r.trackers.isEmpty())
                tr.addView(tv("Nenhuma assinatura conhecida. Sem nota ≠ limpo.", 13, MUT, false));
            for (String t : r.trackers) tr.addView(tv("• " + t, 14, TXT, false));
            LinearLayout perms = card();
            perms.addView(tv("Permissões sensíveis concedidas: " + r.sensitiveCount,
                    16, TXT, true));
            if (r.grantedGroups.isEmpty())
                perms.addView(tv("Nenhuma dos 12 grupos sensíveis.", 13, MUT, false));
            for (String g : GROUPS.keySet())
                if (r.grantedGroups.contains(g))
                    perms.addView(tv("• " + g + (r.unexpectedGroups.contains(g)
                            ? "  ⚠️ incompatível com " + r.purpose : "  (esperado)"),
                            14, r.unexpectedGroups.contains(g) ? WARN : TXT, false));
            if (r.bgLocation) perms.addView(tv("Localização em segundo plano (o tempo todo)", 13, WARN, true));
            else if (r.preciseLocation) perms.addView(tv("Localização precisa (GPS)", 13, MUT, false));
            LinearLayout doors = card();
            doors.addView(tv("Poderes especiais", 16, TXT, true));
            boolean anyDoor = false;
            if (accessibility.contains(r.pkg)) { doors.addView(tv("• Acessibilidade ativa", 14, WARN, false)); anyDoor = true; }
            if (notifListeners.contains(r.pkg)) { doors.addView(tv("• Lê suas notificações", 14, WARN, false)); anyDoor = true; }
            if (admins.contains(r.pkg)) { doors.addView(tv("• Administrador do dispositivo", 14, WARN, false)); anyDoor = true; }
            if (overlayPkgs.contains(r.pkg)) { doors.addView(tv("• Aparece sobre outros apps", 14, WARN, false)); anyDoor = true; }
            if (installerPkgs.contains(r.pkg)) { doors.addView(tv("• Pode instalar outros apps", 14, WARN, false)); anyDoor = true; }
            if (usagePkgs.contains(r.pkg)) { doors.addView(tv("• Vê quais apps você usa", 14, WARN, false)); anyDoor = true; }
            if (!anyDoor) doors.addView(tv("Nenhum poder especial ativo.", 13, MUT, false));
            LinearLayout btnRow = new LinearLayout(this);
            Button permBtn = btn("Permissões do app");
            final String pkgF = r.pkg;
            permBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openAppPermissions(pkgF); }
            });
            btnRow.addView(permBtn);
            Button detBtn = btnSecondary("Detalhes do app");
            detBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openAppDetails(pkgF); }
            });
            btnRow.addView(detBtn);
            c.addView(btnRow);
        }
        shell.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        shell.addView(bottomNav());
        setContentView(shell);
    }

    LinearLayout bottomNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(0xFF0E1830);
        nav.setPadding(dp(8), dp(6), dp(8), dp(8));
        String[] labels = {"Início", "Ameaças", "Apps", "Aparelho"};
        String[] icons = {"⌂", "⚠", "▦", "▣"};
        int alerts = 0;
        for (AppRow r : userApps) if ("Suspeito".equals(r.riskCategory)
                || "Alto risco".equals(r.riskCategory)) alerts++;
        for (int i = 0; i < 4; i++) {
            final int tab = i;
            TextView item = new TextView(this);
            String badge = (i == 1 && alerts > 0) ? " (" + alerts + ")" : "";
            item.setText(icons[i] + "\n" + labels[i] + badge);
            item.setGravity(Gravity.CENTER);
            item.setTextSize(12);
            boolean selected = !detailOpen && currentTab == i;
            item.setTextColor(selected ? ACC : MUT);
            item.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            if (selected) item.setBackground(round(CARD2, 12));
            item.setPadding(0, dp(6), 0, dp(6));
            item.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            item.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    detailOpen = false; currentTab = tab; render();
                }
            });
            nav.addView(item);
        }
        return nav;
    }

    void render() {
        detailOpen = false;
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(BG);
        if (tabBuilders[currentTab] != null) {
            tabBuilders[currentTab].run();
            tabBuilders[currentTab] = null;
        }
        ScrollView sv = tabScrolls[currentTab];
        if (sv.getParent() != null) ((ViewGroup) sv.getParent()).removeView(sv);
        shell.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        shell.addView(bottomNav());
        setContentView(shell);
        final ScrollView fsv = sv;
        final int y = tabScrollY[currentTab];
        if (y > 0) fsv.post(new Runnable() {
            public void run() { fsv.scrollTo(0, y); }
        });
    }
}
