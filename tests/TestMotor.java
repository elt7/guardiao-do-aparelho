package com.diego.guardiaoaparelho;
import android.content.pm.ApplicationInfo;
import java.nio.file.*;
import java.util.*;

/** Testes v4.2 (JVM simulados, sem aparelho): 19 da v4.1 + 9 novos. */
public class TestMotor {
    static int passed = 0, failed = 0;
    static void check(String n, boolean ok, String d) {
        if (ok) { passed++; System.out.println("OK   " + n); }
        else { failed++; System.out.println("FAIL " + n + " — " + d); }
    }
    static MainActivity.AppRow app(String pkg) {
        MainActivity.AppRow r = new MainActivity.AppRow();
        r.pkg = pkg; r.label = pkg; r.activityCount = 1;
        r.firstInstall = System.currentTimeMillis() - 200L * 86400000L;
        return r;
    }
    static void sign(MainActivity.AppRow r, String... h) {
        r.signerHashes.addAll(Arrays.asList(h));
        r.signerHistoryHashes.addAll(Arrays.asList(h));
        r.signerHash = h.length > 0 ? h[0] : null;
    }
    static void score(MainActivity.AppRow r, String... doors) {
        List<String> acc = new ArrayList<>(), notif = new ArrayList<>(), adm = new ArrayList<>();
        Set<String> ov = new HashSet<>(), inst = new HashSet<>(), use = new HashSet<>();
        for (String d : doors) {
            if (d.equals("acc")) acc.add(r.pkg);
            if (d.equals("notif")) notif.add(r.pkg);
            if (d.equals("admin")) adm.add(r.pkg);
            if (d.equals("overlay")) ov.add(r.pkg);
            if (d.equals("installer")) inst.add(r.pkg);
            if (d.equals("usage")) use.add(r.pkg);
        }
        MainActivity.scoreSpy(r, acc, notif, adm, ov, inst, use);
    }
    static Set<String> set(String... v) { return new HashSet<>(Arrays.asList(v)); }
    static boolean alert(MainActivity.AppRow r) {
        return "Suspeito".equals(r.riskCategory) || "Alto risco".equals(r.riskCategory);
    }

    public static void main(String[] args) throws Exception {
        Set<String> platform = set("plat0001");
        Set<String> google = set("gms00001", "vending1", "photos01", "safety01");
        Set<String> samsung = set("sam00001", "sam00002");

        MainActivity.AppRow photos = app("com.google.android.apps.photos");
        photos.installer = "com.android.vending"; sign(photos, "proprio1");
        MainActivity.classify(photos, platform, google, samsung); score(photos);
        check("1 Google Play Store chave própria não é inconsistência",
                !photos.identityInconsistent && photos.identityUnverified
                        && "Informativo".equals(photos.riskCategory),
                photos.classification + " / " + photos.riskCategory + " " + photos.spyScore);

        MainActivity.AppRow fake = app("com.google.android.gms.falso");
        fake.installer = "com.android.packageinstaller"; sign(fake, "estranho");
        fake.hiddenIcon = true;
        MainActivity.classify(fake, platform, google, samsung); score(fake, "acc");
        check("2 Impostor Google APK = inconsistência + suspeito/alto",
                fake.identityInconsistent && alert(fake),
                fake.classification + " / " + fake.riskCategory + " " + fake.spyScore);

        MainActivity.AppRow ims = app("com.google.android.ims");
        ims.installer = "com.android.vending"; sign(ims, "proprio2");
        ims.hiddenIcon = true; ims.serviceCount = 5;
        MainActivity.classify(ims, platform, google, samsung); score(ims);
        check("3 Carrier Services sem ícone não pontua ícone",
                !MainActivity.iconSuspicious(ims) && "Informativo".equals(ims.riskCategory),
                ims.classification + " / " + ims.riskCategory + " " + ims.spyScore);

        MainActivity.AppRow safety = app("com.google.android.safetycore");
        safety.systemFlag = true; safety.updatedSystem = true;
        safety.installer = "com.android.vending"; sign(safety, "safety01");
        safety.hiddenIcon = true;
        MainActivity.classify(safety, platform, google, samsung); score(safety);
        check("4 SafetyCore sem ícone = Informativo assinatura compatível",
                safety.trustedVendor && !MainActivity.iconSuspicious(safety)
                        && "Informativo".equals(safety.riskCategory),
                safety.classification + " / " + safety.riskCategory);

        MainActivity.AppRow rotated = app("com.google.android.calculator");
        rotated.installer = "com.android.packageinstaller"; sign(rotated, "novo0001");
        rotated.signerHistoryHashes.add("gms00001");
        MainActivity.classify(rotated, platform, google, samsung); score(rotated);
        check("5 Rotação reconhecida pelo histórico",
                rotated.trustedVendor && !rotated.identityInconsistent, rotated.classification);

        MainActivity.AppRow multi = app("com.google.android.contacts");
        multi.installer = "com.android.packageinstaller"; sign(multi, "outro001", "photos01");
        MainActivity.classify(multi, platform, google, samsung);
        check("5b Múltiplos assinantes por interseção",
                multi.trustedVendor && !multi.identityInconsistent, multi.classification);

        MainActivity.AppRow failInst = app("com.exemplo.qualquer");
        failInst.installerReadFailed = true; sign(failInst, "abc00001");
        MainActivity.classify(failInst, platform, google, samsung); score(failInst);
        MainActivity.Check chk = new MainActivity.Check("Origem", "NÃO VERIFICADO", "falha");
        check("6 Falha instalador = não verificada, 0 pontos",
                "não verificada".equals(failInst.originKind) && failInst.spyScore == 0
                        && !chk.verified(),
                failInst.originKind + " / " + failInst.spyScore);

        MainActivity.AppRow onlyAcc = app("com.exemplo.acessibilidade");
        onlyAcc.installer = "com.android.vending"; sign(onlyAcc, "acc00001");
        MainActivity.classify(onlyAcc, platform, google, samsung); score(onlyAcc, "acc");
        MainActivity.AppRow onlyId = app("com.google.android.fake2");
        onlyId.installer = "com.android.packageinstaller"; sign(onlyId, "estranh2");
        MainActivity.classify(onlyId, platform, google, samsung); score(onlyId);
        check("7 Sem dupla penalização",
                onlyAcc.spyScore >= 25 && onlyAcc.independentScore == 0
                        && MainActivity.contextualDeduction(Arrays.asList(onlyAcc)) == 0
                        && MainActivity.contextualDeduction(Arrays.asList(onlyId)) == 4,
                "acc=" + onlyAcc.spyScore + "/" + onlyAcc.independentScore
                        + " idIndep=" + onlyId.independentScore);

        MainActivity.AppRow tr = app("com.exemplo.jogo");
        tr.category = ApplicationInfo.CATEGORY_GAME;
        tr.installer = "com.android.vending"; sign(tr, "jogo0001");
        tr.trackers.addAll(Arrays.asList("Meta / Facebook", "AppsFlyer"));
        MainActivity.classify(tr, platform, google, samsung); score(tr);
        check("8 Trackers = privacidade, não risco",
                "Informativo".equals(tr.riskCategory)
                        && tr.recommendation.contains("privacidade"),
                tr.riskCategory + " / " + tr.recommendation);

        MainActivity.AppRow samStore = app("com.samsung.android.app.galaxy");
        samStore.installer = "com.sec.android.app.samsungapps";
        sign(samStore, "samprop1"); samStore.hiddenIcon = true;
        MainActivity.classify(samStore, platform, google, samsung); score(samStore);
        check("9 Samsung loja conhecida chave própria não é fraude",
                !samStore.identityInconsistent && samStore.identityUnverified
                        && !MainActivity.iconSuspicious(samStore),
                samStore.classification + " / " + samStore.riskCategory);

        MainActivity.AppRow sam = app("com.samsung.android.app.aodservice");
        sam.systemFlag = true; sign(sam, "sam00002"); sam.hiddenIcon = true;
        MainActivity.classify(sam, platform, google, samsung); score(sam, "acc", "notif");
        check("9b Samsung assinatura compatível = Informativo",
                sam.trustedVendor && "Informativo".equals(sam.riskCategory),
                sam.classification + " / " + sam.riskCategory);

        String manifest = new String(Files.readAllBytes(
                Paths.get("app/AndroidManifest.xml")), "UTF-8");
        check("10 Sem INTERNET + provedor .txt + v4.2",
                !manifest.contains("uses-permission android:name=\"android.permission.INTERNET\"")
                        && manifest.contains("QUERY_ALL_PACKAGES")
                        && manifest.contains("guardiaoaparelho.reports")
                        && manifest.contains("4.2"), "manifest");

        MainActivity.AppRow gms = app("com.google.android.gms");
        gms.systemFlag = true; sign(gms, "gms00001");
        gms.grantedGroups.addAll(Arrays.asList("📍 Localização", "👥 Contatos",
                "📷 Câmera", "🎙️ Microfone"));
        MainActivity.classify(gms, platform, google, samsung);
        score(gms, "acc", "notif", "admin");
        check("R1 GMS assinatura compatível = Informativo",
                gms.trustedVendor && "Informativo".equals(gms.riskCategory),
                gms.classification + " / " + gms.riskCategory);

        MainActivity.AppRow msg = app("com.exemplo.chat");
        msg.category = ApplicationInfo.CATEGORY_SOCIAL;
        msg.installer = "com.android.vending"; sign(msg, "chat0001");
        msg.grantedGroups.addAll(Arrays.asList("📷 Câmera", "🎙️ Microfone",
                "👥 Contatos", "📁 Arquivos e mídia"));
        msg.sensitiveCount = msg.grantedGroups.size();
        MainActivity.classify(msg, platform, google, samsung); score(msg, "notif");
        check("R2 Mensagens não é suspeito",
                !alert(msg) && msg.unexpectedGroups.isEmpty(),
                msg.riskCategory + " " + msg.spyScore);

        MainActivity.AppRow auto = app("com.exemplo.automacao");
        auto.category = ApplicationInfo.CATEGORY_ACCESSIBILITY;
        auto.installer = "com.android.vending"; sign(auto, "auto0001");
        MainActivity.classify(auto, platform, google, samsung); score(auto, "acc", "overlay");
        check("R3 Automação não é suspeito", !alert(auto),
                auto.riskCategory + " " + auto.spyScore);

        MainActivity.AppRow spy = app("com.desconhecido.servico");
        spy.installer = "com.android.packageinstaller"; sign(spy, "spy00001");
        spy.hiddenIcon = true; spy.bgLocation = true;
        spy.grantedGroups.addAll(Arrays.asList("💬 SMS", "👥 Contatos", "📍 Localização"));
        MainActivity.classify(spy, platform, google, samsung);
        score(spy, "acc", "notif", "admin");
        check("R4 Desconhecido combinado = Alto risco",
                "Alto risco".equals(spy.riskCategory) && spy.spyReasons.size() >= 4,
                spy.riskCategory + " " + spy.spyScore);

        MainActivity.AppRow apk = app("com.exemplo.manual");
        apk.installer = "com.android.packageinstaller"; sign(apk, "apk00001");
        MainActivity.classify(apk, platform, google, samsung); score(apk);
        check("R5 APK manual sozinho = Informativo",
                "Informativo".equals(apk.riskCategory)
                        && "manual (APK)".equals(apk.originKind),
                apk.riskCategory + " " + apk.spyScore);

        MainActivity.AppRow font = app("com.exemplo.fonts");
        font.installer = "com.android.vending"; sign(font, "font0001");
        font.grantedGroups.addAll(Arrays.asList("💬 SMS", "🎙️ Microfone", "👥 Contatos"));
        MainActivity.classify(font, platform, google, samsung); score(font);
        check("R6 Fontes SMS/mic = suspeito", alert(font),
                font.purpose + " / " + font.riskCategory + " " + font.spyScore);

        MainActivity.AppRow hidden = app("com.exemplo.escondido");
        hidden.installer = "com.android.vending"; sign(hidden, "hid00001");
        hidden.hiddenIcon = true;
        MainActivity.classify(hidden, platform, google, samsung); score(hidden);
        check("R7 Sem ícone sozinho = Atenção",
                "Atenção".equals(hidden.riskCategory),
                hidden.riskCategory + " " + hidden.spyScore);

        // ----- v4.2: 9 testes novos -----
        // V1 certificado compartilhado Google/Samsung não rotula fabricante
        MainActivity.AppRow androidPkg = app("android");
        androidPkg.systemFlag = true; sign(androidPkg, "plat0001");
        MainActivity.AppRow gOverlay = app("com.google.android.overlay.modules.x");
        gOverlay.systemFlag = true; sign(gOverlay, "shared01");
        MainActivity.AppRow samWifi = app("com.samsung.android.wifi.resources");
        samWifi.systemFlag = true; sign(samWifi, "shared01");
        MainActivity.AppRow gmsSys = app("com.google.android.gms");
        gmsSys.systemFlag = true; sign(gmsSys, "gms00001");
        MainActivity.AppRow samSys = app("com.samsung.android.app.aodservice");
        samSys.systemFlag = true; sign(samSys, "sam00001");
        MainActivity.classifyAll(Arrays.asList(androidPkg, gOverlay, samWifi,
                gmsSys, samSys));
        check("V1 Certificado compartilhado não vira Google nem Samsung",
                !samWifi.classification.contains("Google")
                        && !gOverlay.classification.contains("Samsung")
                        && samWifi.classification.contains("compartilhado")
                        && gmsSys.classification.contains("referência Google")
                        && samSys.classification.contains("referência Samsung"),
                samWifi.classification + " / " + gOverlay.classification);

        // V2 Samsung com certificado de plataforma: rótulo sem marca
        MainActivity.AppRow samPlat = app("com.samsung.android.provider.x");
        samPlat.systemFlag = true; sign(samPlat, "plat0001");
        MainActivity.classify(samPlat, platform, google, samsung); score(samPlat);
        check("V2 Samsung plataforma = componente de sistema, sem marca",
                samPlat.classification.equals(
                        "Componente de sistema — assinatura de plataforma")
                        && samPlat.trustedVendor,
                samPlat.classification);

        // V3 Fonte Monotype sem permissões/atividades, origem desconhecida
        MainActivity.AppRow mono = app("com.monotype.android.font.chococooky");
        mono.installer = null; mono.activityCount = 0; mono.serviceCount = 0;
        mono.hiddenIcon = true; sign(mono, "shared01");
        MainActivity.classify(mono, platform, google, samsung); score(mono);
        check("V3 Fonte sem sinais + origem desconhecida = Informativo 0",
                mono.spyScore == 0 && "Informativo".equals(mono.riskCategory)
                        && "desconhecida".equals(mono.originKind),
                mono.classification + " / " + mono.riskCategory + " " + mono.spyScore);

        // V4 Origem desconhecida sem outros sinais (componente genérico)
        MainActivity.AppRow comp = app("com.exemplo.componente");
        comp.installer = null; comp.activityCount = 0; sign(comp, "comp0001");
        MainActivity.classify(comp, platform, google, samsung); score(comp);
        check("V4 Origem desconhecida isolada = Informativo",
                "Informativo".equals(comp.riskCategory) && comp.spyScore == 0,
                comp.riskCategory + " " + comp.spyScore);

        // V5 Origem desconhecida + poder especial = atenção/suspeito
        MainActivity.AppRow unkAdmin = app("com.exemplo.desconhecido");
        unkAdmin.installer = null; sign(unkAdmin, "unk00001");
        MainActivity.classify(unkAdmin, platform, google, samsung);
        score(unkAdmin, "admin");
        check("V5 Origem desconhecida + admin pontua combinada",
                alert(unkAdmin) && unkAdmin.spyScore >= 35,
                unkAdmin.riskCategory + " " + unkAdmin.spyScore);

        // V6 Overlay isolado entra no independente (não some da nota)
        MainActivity.AppRow ovOnly = app("com.exemplo.overlay");
        ovOnly.installer = "com.android.vending"; sign(ovOnly, "ov000001");
        MainActivity.classify(ovOnly, platform, google, samsung);
        score(ovOnly, "overlay");
        check("V6 Overlay isolado: independente 15, contextual 1",
                ovOnly.independentScore == 15 && ovOnly.directDoorPoints == 0
                        && MainActivity.contextualDeduction(
                                Arrays.asList(ovOnly)) == 1,
                "indep=" + ovOnly.independentScore + " portas="
                        + ovOnly.directDoorPoints);

        // V7 Overlay combinado: porta direta não conta de novo
        MainActivity.AppRow ovAcc = app("com.exemplo.overlayacc");
        ovAcc.installer = "com.android.vending"; sign(ovAcc, "ovacc001");
        MainActivity.classify(ovAcc, platform, google, samsung);
        score(ovAcc, "acc", "overlay");
        check("V7 Overlay+acessibilidade: só overlay no independente",
                ovAcc.spyScore == 45 && ovAcc.independentScore == 15
                        && ovAcc.directDoorPoints == 30
                        && MainActivity.contextualDeduction(
                                Arrays.asList(ovAcc)) == 1,
                ovAcc.spyScore + "/" + ovAcc.independentScore + "/"
                        + ovAcc.directDoorPoints);

        // V8 Sem dupla penalização (instalador/acessibilidade diretos)
        MainActivity.AppRow instOnly = app("com.exemplo.instalador");
        instOnly.installer = "com.android.vending"; sign(instOnly, "inst0001");
        MainActivity.classify(instOnly, platform, google, samsung);
        score(instOnly, "installer");
        check("V8 Porta direta fora do contextual (sem dupla)",
                instOnly.independentScore == 0
                        && MainActivity.contextualDeduction(
                                Arrays.asList(instOnly, onlyAcc)) == 0,
                "instIndep=" + instOnly.independentScore);

        // V9 Preservação: origem desconhecida COM interface continua +10
        MainActivity.AppRow unkUi = app("com.exemplo.comui");
        unkUi.installer = null; sign(unkUi, "unkui001");
        MainActivity.classify(unkUi, platform, google, samsung); score(unkUi);
        check("V9 Origem desconhecida com UI = Atenção (preservado)",
                "Atenção".equals(unkUi.riskCategory) && unkUi.spyScore == 10,
                unkUi.riskCategory + " " + unkUi.spyScore);

        System.out.println("\n" + passed + " passaram, " + failed + " falharam");
        if (failed > 0) System.exit(1);
    }
}
