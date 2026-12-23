package com.diego.guardiaoaparelho;

import android.app.Activity;
import android.app.AppOpsManager;
import android.app.KeyguardManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Method;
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
    static final int BG = 0xFF0F172A, CARD = 0xFF1E293B, TXT = 0xFFF1F5F9,
            MUT = 0xFF94A3B8, ACC = 0xFF4ADE80, WARN = 0xFFFACC15,
            BAD = 0xFFF87171, BLUE = 0xFF38BDF8;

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
    }

    static class AppRow {
        String pkg, label, installer;
        boolean system, sideload;
        long firstInstall;
        int sensitiveCount;
        Set<String> grantedGroups = new HashSet<>();
    }

    LinearLayout root;
    boolean firstResume = true;
    String reportText = "";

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
    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(CARD, 14));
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
        buildUI();
    }
    @Override protected void onResume() {
        super.onResume();
        // Ao voltar das configurações, refaz a auditoria com os dados novos
        if (firstResume) { firstResume = false; return; }
        buildUI();
    }

    // ---------- leitura do sistema ----------

    List<AppRow> loadApps() {
        List<AppRow> out = new ArrayList<>();
        PackageManager pm = getPackageManager();
        List<PackageInfo> pkgs;
        try {
            pkgs = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS);
        } catch (Exception e) { return out; }
        for (PackageInfo pi : pkgs) {
            if (pi.applicationInfo == null) continue;
            AppRow r = new AppRow();
            r.pkg = pi.packageName;
            r.label = String.valueOf(pm.getApplicationLabel(pi.applicationInfo));
            r.system = (pi.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    && (pi.applicationInfo.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
            r.firstInstall = pi.firstInstallTime;
            r.installer = installerOf(pi.packageName);
            r.sideload = !r.system && !"com.android.vending".equals(r.installer);
            if (pi.requestedPermissions != null) {
                for (int i = 0; i < pi.requestedPermissions.length; i++) {
                    boolean granted = pi.requestedPermissionsFlags != null
                            && i < pi.requestedPermissionsFlags.length
                            && (pi.requestedPermissionsFlags[i]
                                & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0;
                    if (!granted) continue;
                    for (Map.Entry<String, String[]> g : GROUPS.entrySet()) {
                        for (String p : g.getValue())
                            if (p.equals(pi.requestedPermissions[i]))
                                r.grantedGroups.add(g.getKey());
                    }
                }
            }
            r.sensitiveCount = r.grantedGroups.size();
            out.add(r);
        }
        Collections.sort(out, new Comparator<AppRow>() {
            public int compare(AppRow a, AppRow b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return out;
    }

    String installerOf(String pkg) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                return getPackageManager().getInstallSourceInfo(pkg).getInstallingPackageName();
            }
            return getPackageManager().getInstallerPackageName(pkg);
        } catch (Exception e) { return null; }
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
        } catch (Exception ignored) {}
        return out;
    }

    boolean appOpAllowed(String op, AppRow r) {
        try {
            AppOpsManager ao = (AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
            int uid = getPackageManager().getApplicationInfo(r.pkg, 0).uid;
            return ao.checkOpNoThrow(op, uid, r.pkg) == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) { return false; }
    }

    String systemProp(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method m = sp.getMethod("get", String.class, String.class);
            String v = (String) m.invoke(null, key, "");
            return v == null || v.isEmpty() ? null : v;
        } catch (Exception e) { return null; }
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
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openAppPermissions(r.pkg); }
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

    void buildUI() {
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(28));
        sv.addView(root);
        setContentView(sv);

        List<AppRow> apps = loadApps();
        Map<String, AppRow> byPkg = new HashMap<>();
        List<AppRow> userApps = new ArrayList<>();
        for (AppRow r : apps) {
            byPkg.put(r.pkg, r);
            if (!r.system && !r.pkg.equals(getPackageName())) userApps.add(r);
        }

        // Portas abertas (só apps do usuário contam para a nota;
        // serviços do próprio sistema são listados à parte)
        List<String> accessibility = secureComponents(
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        List<String> notifListeners = secureComponents("enabled_notification_listeners");
        List<String> admins = new ArrayList<>();
        try {
            DevicePolicyManager dpm =
                    (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
            List<ComponentName> act = dpm.getActiveAdmins();
            if (act != null) for (ComponentName cn : act)
                if (!admins.contains(cn.getPackageName())) admins.add(cn.getPackageName());
        } catch (Exception ignored) {}
        List<AppRow> overlay = new ArrayList<>(), installers = new ArrayList<>();
        for (AppRow r : userApps) {
            if (appOpAllowed(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, r)) overlay.add(r);
            if (appOpAllowed("android:request_install_packages", r)) installers.add(r);
        }

        // Saúde do aparelho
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
        int adb = Settings.Global.getInt(getContentResolver(),
                Settings.Global.ADB_ENABLED, 0);
        int devOpts = Settings.Global.getInt(getContentResolver(),
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0);
        String verifiedBoot = systemProp("ro.boot.verifiedbootstate");
        String flashLocked = systemProp("ro.boot.flash.locked");
        String dnsMode = Settings.Global.getString(getContentResolver(), "private_dns_mode");
        String dnsHost = Settings.Global.getString(getContentResolver(), "private_dns_specifier");
        Boolean vpn = vpnActive();

        List<AppRow> sideloaded = new ArrayList<>();
        for (AppRow r : userApps) if (r.sideload) sideloaded.add(r);
        int manySensitive = 0;
        for (AppRow r : userApps) if (r.sensitiveCount >= 4) manySensitive++;

        // ----- Nota de Proteção (deduções transparentes) -----
        int score = 100, measured = 0, totalChecks = 0;
        List<String> deductions = new ArrayList<>();
        totalChecks++; if (lockSecure != null) { measured++;
            if (!lockSecure) { score -= 25; deductions.add("-25 sem bloqueio de tela seguro"); } }
        totalChecks++; if (biometric != null) { measured++;
            if (!biometric) { score -= 10; deductions.add("-10 sem biometria cadastrada"); } }
        totalChecks++; if (patchMonths != null) { measured++;
            if (patchMonths > 12) { score -= 20;
                deductions.add("-20 patch de segurança com " + patchMonths + " meses"); }
            else if (patchMonths > 6) { score -= 10;
                deductions.add("-10 patch de segurança com " + patchMonths + " meses"); }
            else if (patchMonths > 3) { score -= 5;
                deductions.add("-5 patch de segurança com " + patchMonths + " meses"); } }
        totalChecks++; measured++;
        if (adb == 1) { score -= 10; deductions.add("-10 depuração USB ligada"); }
        totalChecks++; measured++;
        if (devOpts == 1) { score -= 5; deductions.add("-5 opções de desenvolvedor ligadas"); }
        int accUser = countUser(accessibility, byPkg);
        totalChecks++; measured++;
        if (accUser > 0) { int d = Math.min(15, accUser * 8); score -= d;
            deductions.add("-" + d + " acessibilidade ativa em " + accUser + " app(s)"); }
        int adminUser = countUser(admins, byPkg);
        totalChecks++; measured++;
        if (adminUser > 0) { int d = Math.min(10, adminUser * 10); score -= d;
            deductions.add("-" + d + " administrador do dispositivo ativo"); }
        int notifUser = countUser(notifListeners, byPkg);
        totalChecks++; measured++;
        if (notifUser > 0) { int d = Math.min(10, notifUser * 5); score -= d;
            deductions.add("-" + d + " ouvinte(s) de notificação ativo(s)"); }
        totalChecks++; measured++;
        if (!installers.isEmpty()) { int d = Math.min(10, installers.size() * 5); score -= d;
            deductions.add("-" + d + " app(s) podem instalar outros apps"); }
        totalChecks++; measured++;
        if (!sideloaded.isEmpty()) { int d = Math.min(10, sideloaded.size() * 2); score -= d;
            deductions.add("-" + d + " app(s) fora da Play Store"); }
        totalChecks++; measured++;
        if (manySensitive > 0) { int d = Math.min(10, manySensitive * 2); score -= d;
            deductions.add("-" + d + " app(s) com 4+ permissões sensíveis"); }
        if (score < 0) score = 0;
        boolean hasScore = measured >= totalChecks - 2;
        String level = !hasScore ? "Sem nota"
                : score >= 80 ? "Proteção Alta"
                : score >= 50 ? "Proteção Média" : "Proteção Baixa";

        // Histórico local (só neste aparelho)
        SharedPreferences prefs = getSharedPreferences("auditorias", MODE_PRIVATE);
        String prev = prefs.getString("ultima", null);
        String today = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("pt-BR"))
                .format(new Date());
        if (hasScore) prefs.edit().putString("ultima", today + " — " + score + "/100").apply();

        // ----- Cabeçalho -----
        root.addView(tv("🛡️ Guardião do Aparelho", 26, TXT, true));
        root.addView(tv("Auditor de privacidade 100% offline. Este app não tem permissão "
                + "de internet: nada sai do seu aparelho, nem se ele quisesse. "
                + "A única permissão é enxergar a lista de apps instalados.",
                13, MUT, false));

        LinearLayout scoreCard = card();
        scoreCard.addView(tv(hasScore ? score + "/100" : "Sem nota", 40,
                score >= 80 ? ACC : score >= 50 ? WARN : BAD, true));
        scoreCard.addView(tv(level + "  •  " + measured + " de " + totalChecks
                + " verificações medidas", 15, TXT, true));
        if (deductions.isEmpty() && hasScore)
            scoreCard.addView(tv("Nenhuma dedução nesta auditoria. 🎉", 13, MUT, false));
        for (String d : deductions) scoreCard.addView(tv("• " + d, 13, WARN, false));
        if (prev != null)
            scoreCard.addView(tv("Auditoria anterior: " + prev, 12, MUT, false));
        LinearLayout btnRow = new LinearLayout(this);
        Button refresh = btn("🔄 Auditar de novo");
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { buildUI(); }
        });
        btnRow.addView(refresh);
        Button share = btn("📤 Compartilhar relatório");
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, reportText);
                startActivity(Intent.createChooser(i, "Compartilhar relatório"));
            }
        });
        btnRow.addView(share);
        scoreCard.addView(btnRow);

        StringBuilder rep = new StringBuilder();
        rep.append("🛡️ Guardião do Aparelho — ").append(today).append("\n");
        rep.append("Nota de Proteção: ")
           .append(hasScore ? score + "/100 (" + level + ")" : "Sem nota").append("\n");
        for (String d : deductions) rep.append("• ").append(d).append("\n");

        // ----- Quem tem acesso ao quê -----
        section("Quem tem acesso ao quê",
                "Apps seus com permissão sensível concedida. Toque num grupo para abrir; "
                + "toque num app para ir direto às permissões dele.");
        for (String group : GROUPS.keySet()) {
            final List<AppRow> inGroup = new ArrayList<>();
            for (AppRow r : userApps) if (r.grantedGroups.contains(group)) inGroup.add(r);
            Collections.sort(inGroup, new Comparator<AppRow>() {
                public int compare(AppRow a, AppRow b) {
                    return b.sensitiveCount - a.sensitiveCount;
                }
            });
            rep.append(group).append(": ").append(inGroup.size()).append(" app(s)\n");
            LinearLayout c = card();
            final LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setVisibility(View.GONE);
            TextView head = tv(group + " — " + inGroup.size() + " app(s)  ▸", 16, TXT, true);
            head.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    body.setVisibility(body.getVisibility() == View.VISIBLE
                            ? View.GONE : View.VISIBLE);
                }
            });
            c.addView(head);
            if (inGroup.isEmpty())
                body.addView(tv("Nenhum app seu com essa permissão. ✅", 13, MUT, false));
            for (AppRow r : inGroup)
                body.addView(appRowView(r, r.sensitiveCount >= 4
                        ? "⚠️ " + r.sensitiveCount + " permissões sensíveis no total" : null));
            c.addView(body);
        }

        // ----- Portas abertas -----
        section("Portas abertas",
                "Poderes especiais que quase ninguém confere. Confira se você reconhece cada um.");
        doorCard("♿ Acessibilidade ativa",
                "Pode ler a tela e tocar por você — caminho clássico de app espião.",
                accessibility, byPkg, Settings.ACTION_ACCESSIBILITY_SETTINGS, rep);
        doorCard("👑 Administradores do dispositivo",
                "Podem impedir desinstalação e apagar o aparelho.",
                admins, byPkg, "android.settings.DEVICE_ADMIN_SETTINGS", rep);
        doorCard("🔔 Ouvintes de notificação",
                "Leem suas notificações, inclusive códigos de banco.",
                notifListeners, byPkg, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, rep);

        LinearLayout overlayCard = card();
        overlayCard.addView(tv("🪟 Aparecer sobre outros apps — " + overlay.size()
                + " app(s)", 16, TXT, true));
        overlayCard.addView(tv("Overlay pode desenhar telas falsas por cima de outros apps.",
                13, MUT, false));
        for (AppRow r : overlay) overlayCard.addView(appRowView(r, null));
        overlayCard.addView(openBtn("Abrir configurações de overlay",
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        rep.append("Overlay: ").append(overlay.size()).append(" app(s)\n");

        LinearLayout installCard = card();
        installCard.addView(tv("📦 Podem instalar outros apps — " + installers.size()
                + " app(s)", 16, TXT, true));
        installCard.addView(tv("Fontes desconhecidas liberadas por app.", 13, MUT, false));
        for (AppRow r : installers) installCard.addView(appRowView(r, null));
        installCard.addView(openBtn("Abrir configurações de instalação",
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES));
        rep.append("Instalar apps: ").append(installers.size()).append(" app(s)\n");

        LinearLayout netCard = card();
        netCard.addView(tv("🌐 VPN e DNS privado", 16, TXT, true));
        netCard.addView(tv("VPN: " + (vpn == null ? "Sem nota (não consegui medir)"
                : vpn ? "ativa (interface de túnel detectada)" : "nenhuma detectada"),
                14, TXT, false));
        String dnsText;
        if (dnsMode == null) dnsText = "Sem nota (aparelho não expôs)";
        else if ("hostname".equals(dnsMode))
            dnsText = "ligado em " + (dnsHost != null ? dnsHost : "(sem nome)");
        else if ("opportunistic".equals(dnsMode)) dnsText = "automático";
        else if ("off".equals(dnsMode)) dnsText = "desligado";
        else dnsText = dnsMode;
        netCard.addView(tv("DNS privado: " + dnsText, 14, TXT, false));
        netCard.addView(openBtn("Abrir DNS privado",
                "android.settings.PRIVATE_DNS_SETTINGS"));
        rep.append("VPN: ").append(vpn == null ? "Sem nota" : vpn ? "ativa" : "nenhuma")
           .append(" • DNS privado: ").append(dnsText).append("\n");

        // ----- Fora da loja / recentes -----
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
        rep.append("Fora da Play Store: ").append(sideloaded.size()).append(" app(s)\n");

        long cutoff = System.currentTimeMillis() - 30L * 24 * 3600 * 1000;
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

        // ----- Saúde do aparelho / checklist -----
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
        checkRow(health, adb == 0, "Depuração USB",
                adb == 1 ? "LIGADA" : "desligada",
                Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
        checkRow(health, devOpts == 0, "Opções de desenvolvedor",
                devOpts == 1 ? "ligadas" : "desligadas",
                Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
        Boolean bootOk = null;
        if (verifiedBoot != null) bootOk = "green".equals(verifiedBoot);
        else if (flashLocked != null) bootOk = "1".equals(flashLocked);
        checkRow(health, bootOk, "Boot verificado / bootloader travado",
                bootOk == null ? "Sem nota (aparelho não expôs)"
                        : bootOk ? "verificado" : "ATENÇÃO: " + verifiedBoot,
                Settings.ACTION_DEVICE_INFO_SETTINGS);
        rep.append("Patch: ").append(patch != null ? patch : "Sem nota")
           .append(" • Bloqueio: ").append(lockSecure == null ? "Sem nota" : lockSecure)
           .append(" • USB debug: ").append(adb == 1 ? "ligada" : "desligada").append("\n");

        root.addView(tv("\nComo a nota funciona: começa em 100 e cada problema medido "
                + "desconta o valor mostrado. O que o aparelho não expõe fica “Sem nota” "
                + "e não desconta nada. Nenhum dado sai daqui: sem internet, sem conta, "
                + "sem coleta.", 12, MUT, false));
        reportText = rep.toString();
    }

    int countUser(List<String> pkgs, Map<String, AppRow> byPkg) {
        int n = 0;
        for (String p : pkgs) if (!isSystemPkg(p, byPkg) && !p.equals(getPackageName())) n++;
        return n;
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
                  Map<String, AppRow> byPkg, String settingsAction, StringBuilder rep) {
        LinearLayout c = card();
        c.addView(tv(title + " — " + pkgs.size(), 16, TXT, true));
        c.addView(tv(desc, 13, MUT, false));
        if (pkgs.isEmpty())
            c.addView(tv("Nenhum ativo. ✅", 14, TXT, false));
        for (String p : pkgs)
            c.addView(pkgRowView(p, byPkg,
                    isSystemPkg(p, byPkg) ? "(do sistema)" : "⚠️ app seu"));
        c.addView(openBtn("Abrir nas configurações", settingsAction));
        rep.append(title).append(": ").append(pkgs.size()).append("\n");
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
}
