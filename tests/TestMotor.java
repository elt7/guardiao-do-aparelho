package com.diego.guardiaoaparelho;
import android.app.AppOpsManager;
import android.content.pm.ApplicationInfo;
import java.nio.file.*;
import java.util.*;

/**
 * Testes v4.2.1 (JVM simulados, sem aparelho): 19 da v4.1 + 9 da v4.2
 * + regressões da auditoria independente (Etapas 6/7).
 */
public class TestMotor {
    // Âncoras Google reais (vistas no GMS/Play Store do aparelho auditado)
    static final String GA1 = "f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83";
    static final String GA2 = "7ce83c1b71f3d572fed04c8d40c5cb10ff75e6d87d9df6fbd53f0468c2905053";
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

    static void testAuditRefresh() {
        MainActivity.Audit before = new MainActivity.Audit();
        MainActivity.Audit after = new MainActivity.Audit();
        MainActivity.AppRow a = app("teste");
        MainActivity.AppRow b = app("teste");
        b.firstInstall = a.firstInstall;
        before.apps = Arrays.asList(a);
        after.apps = Arrays.asList(b);
        check("UI1 Primeira leitura sempre publicada", !after.sameReadings(null), "");
        check("UI2 Mesma leitura em objetos novos preserva a tela", after.sameReadings(before), "");
        b.grantedPerms.add("android.permission.CAMERA");
        check("UI3 Permissão alterada mesmo sem mudança de nota", !after.sameReadings(before), "");
        b.grantedPerms.clear();
        b.signerHashes.add("outro");
        check("UI4 Mudança de certificado atualiza o relatório", !after.sameReadings(before), "");
        b.signerHashes.clear();
        after.appOpsFailures = 1;
        check("UI5 Falha de AppOps invalida a leitura anterior", !after.sameReadings(before), "");
        after.appOpsFailures = 0;
        after.appsLoadFailed = true;
        check("UI6 Falha do PackageManager não mantém nota antiga", !after.sameReadings(before), "");
        after.appsLoadFailed = false;
        after.dnsMode = "off";
        check("UI7 Mudança nas configurações do aparelho", !after.sameReadings(before), "");
        after.dnsMode = null;
        after.apps = Collections.emptyList();
        check("UI8 Remoção de pacote", !after.sameReadings(before), "");
    }

    public static void main(String[] args) throws Exception {
        testAuditRefresh();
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
        // v4.2.1 (P3/G3): APK lateral fora de loja só ganha confiança por
        // âncora offline; o histórico de rotação agora contém a âncora real
        // (antes "gms00001", só referência local — ver teste N11).
        rotated.signerHistoryHashes.add(GA1);
        MainActivity.classify(rotated, platform, google, samsung); score(rotated);
        check("5 Rotação reconhecida pelo histórico",
                rotated.trustedVendor && !rotated.identityInconsistent, rotated.classification);

        MainActivity.AppRow multi = app("com.google.android.contacts");
        multi.installer = "com.android.packageinstaller"; sign(multi, "outro001", GA2); // v4.2.1: âncora (antes "photos01", só local)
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


        // ================= v4.2.1: regressões da auditoria =================
        final long NOW = System.currentTimeMillis();
        final String PLAT = "plat0001", SHR = "b9a42dd5shared01";
        // Mundo parecido com o aparelho real (SM-M236B)
        MainActivity.AppRow wAndroid = app("android"); wAndroid.systemFlag = true; sign(wAndroid, PLAT);
        MainActivity.AppRow wGms = app("com.google.android.gms");
        wGms.systemFlag = true; wGms.updatedSystem = true; wGms.installer = "com.android.vending";
        wGms.signerHashes.add(GA2); wGms.signerHistoryHashes.addAll(Arrays.asList(GA1, GA2));
        wGms.signerHash = GA2;
        MainActivity.AppRow wGx = app("com.google.android.apps.wellbeing"); wGx.systemFlag = true; sign(wGx, "5aad2bee");
        MainActivity.AppRow wGov = app("com.google.android.overlay.gmsconfig.common");
        wGov.systemFlag = true; wGov.activityCount = 0; sign(wGov, SHR);
        MainActivity.AppRow wSov = app("com.samsung.android.wifi.p2paware.resources");
        wSov.systemFlag = true; wSov.activityCount = 0; sign(wSov, SHR);
        MainActivity.AppRow wMonoSys = app("com.monotype.android.font.foundation");
        wMonoSys.systemFlag = true; wMonoSys.activityCount = 0; sign(wMonoSys, SHR);
        MainActivity.AppRow wSam = app("com.samsung.android.app.galaxyfinder"); wSam.systemFlag = true; sign(wSam, "samexcl1");
        MainActivity.AppRow wSamPlat = app("com.sec.android.app.launcher"); wSamPlat.systemFlag = true; sign(wSamPlat, PLAT);
        List<MainActivity.AppRow> monos = new ArrayList<>();
        for (String n : new String[]{"chococooky", "cooljazz", "rosemary", "samsungsans"}) {
            MainActivity.AppRow m = app("com.monotype.android.font." + n);
            m.installer = null; m.activityCount = 0; m.serviceCount = 0; m.hiddenIcon = true;
            m.firstInstall = NOW - 11L * 86400000L; sign(m, SHR); monos.add(m);
        }
        MainActivity.AppRow impPlat = app("com.google.android.systemupdate");
        impPlat.installer = "com.android.packageinstaller"; sign(impPlat, PLAT);
        MainActivity.AppRow impShr = app("com.google.android.update2");
        impShr.installer = "com.android.packageinstaller"; sign(impShr, SHR);
        MainActivity.AppRow impSamShr = app("com.samsung.android.fakeupdate");
        impSamShr.installer = null; sign(impSamShr, SHR);
        MainActivity.AppRow platUser = app("com.exemplo.platsigned"); platUser.installer = null; sign(platUser, PLAT);
        MainActivity.AppRow authSide = app("com.google.android.apps.authenticator2");
        authSide.installer = "com.android.packageinstaller"; sign(authSide, GA1);
        MainActivity.AppRow photosPlay = app("com.google.android.apps.photos");
        photosPlay.installer = "com.android.vending"; sign(photosPlay, "5aad2bee");
        MainActivity.AppRow evilSys = app("com.google.android.evilpreload"); evilSys.systemFlag = true; sign(evilSys, "evil0001");
        MainActivity.AppRow evilUser = app("com.google.android.spy");
        evilUser.installer = "com.android.packageinstaller"; sign(evilUser, "evil0001"); evilUser.hiddenIcon = true;
        MainActivity.AppRow unkCert = app("com.google.android.fake3");
        unkCert.installer = "com.android.packageinstaller"; sign(unkCert, "zzzz0001");
        List<MainActivity.AppRow> world = new ArrayList<>(Arrays.asList(wAndroid, wGms, wGx, wGov, wSov,
                wMonoSys, wSam, wSamPlat, impPlat, impShr, impSamShr, platUser, authSide, photosPlay,
                evilSys, evilUser, unkCert));
        world.addAll(monos);
        MainActivity.classifyAll(world);

        check("N1 Certificado compartilhado real: sem marca Google/Samsung",
                wGov.classification.contains("compartilhado") && wSov.classification.contains("compartilhado")
                        && wMonoSys.classification.contains("compartilhado")
                        && !wGov.classification.contains("Google") && !wSov.classification.contains("Samsung")
                        && wSamPlat.classification.equals("Componente de sistema — assinatura de plataforma"),
                wGov.classification + " / " + wSov.classification);
        check("N2 GMS com rotação reconhecido pela âncora offline",
                wGms.trustedVendor && wGms.classification.contains("âncora"), wGms.classification);
        check("N3 Samsung exclusivo = compatível com referência Samsung",
                wSam.trustedVendor && wSam.classification.contains("referência Samsung"), wSam.classification);
        boolean monoOk = true; String monoD = "";
        for (MainActivity.AppRow m : monos) { score(m);
            monoOk &= m.spyScore == 0 && m.independentScore == 0 && "Informativo".equals(m.riskCategory)
                    && "desconhecida".equals(m.originKind) && !m.originScored;
            monoD += m.pkg + "=" + m.spyScore + " "; }
        check("N4 Monotype (4 do aparelho, cert compartilhado, 11 dias) = 0", monoOk
                && MainActivity.contextualDeduction(monos) == 0, monoD);
        score(impPlat);
        check("N5 Impostor com.google.* com cert de PLATAFORMA = inconsistente/suspeito",
                impPlat.identityInconsistent && alert(impPlat) && impPlat.independentScore >= 25,
                impPlat.classification + " " + impPlat.spyScore);
        score(impShr); score(impSamShr);
        check("N6 Impostor com cert COMPARTILHADO (Google e Samsung) = inconsistente",
                impShr.identityInconsistent && alert(impShr) && impSamShr.identityInconsistent,
                impShr.classification + " / " + impSamShr.classification);
        score(platUser);
        check("N7 App fora do sistema assinado com plataforma = +25, suspeito",
                platUser.platformSignedOutsideSystem && !platUser.trustedVendor
                        && platUser.spyScore == 35 && "Suspeito".equals(platUser.riskCategory)
                        && platUser.independentScore == 35
                        && MainActivity.contextualDeduction(Arrays.asList(platUser)) == 4,
                platUser.classification + " " + platUser.spyScore);
        check("N8 Sistema com plataforma NÃO recebe sinal de plataforma-fora",
                !wAndroid.platformSignedOutsideSystem && !wSamPlat.platformSignedOutsideSystem, "");
        score(authSide);
        check("N9 APK lateral com âncora Google real = confiável (legítimo)",
                authSide.trustedVendor && !authSide.identityInconsistent
                        && authSide.classification.contains("âncora"), authSide.classification);
        score(photosPlay);
        check("N10 Google via Play com referência local = compatível (legítimo)",
                photosPlay.trustedVendor && photosPlay.classification.contains("referência Google")
                        && "Informativo".equals(photosPlay.riskCategory), photosPlay.classification);
        score(evilUser, "acc", "notif");
        Map<String, MainActivity.AppRow> wMap = new HashMap<>();
        for (MainActivity.AppRow x : world) wMap.put(x.pkg, x);
        check("N11 G3: chave de pré-instalado com.google.* NÃO dá confiança a APK lateral",
                !evilUser.trustedVendor && !evilUser.identityInconsistent && evilUser.identityUnverified
                        && "Alto risco".equals(evilUser.riskCategory)
                        && MainActivity.countDirect(Arrays.asList(evilUser.pkg), wMap, "x") == 1,
                evilUser.classification + " " + evilUser.spyScore);
        score(unkCert);
        check("N12 Certificado desconhecido com.google.* = inconsistente",
                unkCert.identityInconsistent && alert(unkCert), unkCert.classification);
        MainActivity.AppRow legacyLocal = app("com.google.android.calculator");
        legacyLocal.installer = "com.android.packageinstaller"; sign(legacyLocal, "novo0001");
        legacyLocal.signerHistoryHashes.add("gms00001");
        MainActivity.classify(legacyLocal, platform, google, samsung);
        check("N13 Dados antigos do teste 5 (só referência local, fora de loja) = não confiável, sem fraude",
                !legacyLocal.trustedVendor && !legacyLocal.identityInconsistent
                        && legacyLocal.identityUnverified
                        && legacyLocal.classification.contains("sem âncora"), legacyLocal.classification);

        // Rotação / múltiplos assinantes (regra isolada da API)
        MainActivity.AppRow rot = new MainActivity.AppRow();
        MainActivity.applySignerHashes(rot, Arrays.asList("bbbb"), Arrays.asList("aaaa", "bbbb"), false, null);
        check("N14 Rotação: atual={novo}, histórico={antigo,novo}",
                rot.signerHashes.equals(set("bbbb")) && rot.signerHistoryHashes.equals(set("aaaa", "bbbb")),
                rot.signerHashes + " " + rot.signerHistoryHashes);
        MainActivity.AppRow mul = new MainActivity.AppRow();
        MainActivity.applySignerHashes(mul, Arrays.asList("cccc", "dddd"), Arrays.asList("eeee"), true, null);
        check("N15 Múltiplos assinantes: todos atuais, histórico ignorado",
                mul.signerHashes.equals(set("cccc", "dddd")) && mul.signerHistoryHashes.equals(set("cccc", "dddd"))
                        && "cccc".equals(mul.signerHash), mul.signerHistoryHashes.toString());
        MainActivity.AppRow leg = new MainActivity.AppRow();
        MainActivity.applySignerHashes(leg, new ArrayList<String>(), null, false, Arrays.asList("ffff"));
        MainActivity.AppRow none = new MainActivity.AppRow();
        MainActivity.applySignerHashes(none, new ArrayList<String>(), null, false, null);
        check("N16 Legado pré-28 só sem atuais; ilegível = conjunto vazio",
                leg.signerHashes.equals(set("ffff")) && none.signerHashes.isEmpty() && none.signerHash == null,
                leg.signerHashes.toString());
        MainActivity.AppRow mulApp = app("com.google.android.apps.x");
        mulApp.installer = "com.android.packageinstaller";
        MainActivity.applySignerHashes(mulApp, Arrays.asList("outro999", GA1), null, true, null);
        MainActivity.classify(mulApp, platform, google, samsung);
        check("N17 Múltiplos assinantes com âncora = confiável",
                mulApp.trustedVendor && !mulApp.identityInconsistent, mulApp.classification);

        // ----- Overlay: 5 cenários -----
        MainActivity.AppRow o1 = app("com.exemplo.o1"); o1.installer = "com.android.vending"; sign(o1, "o1");
        MainActivity.classify(o1, platform, google, samsung); score(o1);
        check("O1 Sem overlay = 0/0/0", o1.spyScore == 0 && o1.independentScore == 0
                && MainActivity.contextualDeduction(Arrays.asList(o1)) == 0, "" + o1.spyScore);
        MainActivity.AppRow o2 = app("com.exemplo.o2"); o2.installer = "com.android.vending"; sign(o2, "o2");
        MainActivity.classify(o2, platform, google, samsung); score(o2, "overlay");
        check("O2 Overlay isolado = Atenção, independente 15, −1",
                o2.spyScore == 15 && "Atenção".equals(o2.riskCategory) && o2.directDoorPoints == 0
                        && o2.independentScore == 15 && MainActivity.contextualDeduction(Arrays.asList(o2)) == 1,
                o2.spyScore + "/" + o2.independentScore);
        MainActivity.AppRow o3 = app("com.exemplo.o3"); o3.installer = "com.android.vending"; sign(o3, "o3");
        o3.bgLocation = true; o3.requestedPerms.add("android.permission.QUERY_ALL_PACKAGES");
        MainActivity.classify(o3, platform, google, samsung); score(o3, "overlay");
        check("O3 Overlay + outros riscos = Suspeito 35, −4",
                o3.spyScore == 35 && "Suspeito".equals(o3.riskCategory) && o3.independentScore == 35
                        && MainActivity.contextualDeduction(Arrays.asList(o3)) == 4, o3.spyScore + "");
        MainActivity.AppRow o4 = app("com.exemplo.o4"); o4.installer = "com.android.vending"; sign(o4, "o4");
        MainActivity.classify(o4, platform, google, samsung); score(o4, "overlay", "acc", "admin", "notif");
        check("O4 Overlay + poderes especiais: portas 75 diretas, overlay 15 só no independente",
                o4.spyScore == 90 && "Alto risco".equals(o4.riskCategory) && o4.directDoorPoints == 75
                        && o4.independentScore == 15 && MainActivity.contextualDeduction(Arrays.asList(o4)) == 1,
                o4.spyScore + "/" + o4.directDoorPoints + "/" + o4.independentScore);
        MainActivity.AppRow o5 = app("com.exemplo.o5"); o5.installer = null; sign(o5, "o5");
        o5.hiddenIcon = true; o5.bgLocation = true; o5.firstInstall = NOW - 3L * 86400000L;
        o5.grantedGroups.addAll(Arrays.asList("💬 SMS", "👥 Contatos"));
        MainActivity.classify(o5, platform, google, samsung); score(o5, "overlay", "acc", "usage");
        check("O5 Múltiplos indicadores = 120, independente 90, −8",
                o5.spyScore == 120 && o5.directDoorPoints == 30 && o5.independentScore == 90
                        && MainActivity.contextualDeduction(Arrays.asList(o5)) == 8,
                o5.spyScore + "/" + o5.directDoorPoints + "/" + o5.independentScore);
        MainActivity.AppRow o6 = app("com.exemplo.tasker"); o6.installer = "com.android.vending"; sign(o6, "o6");
        MainActivity.classify(o6, platform, google, samsung); score(o6, "overlay");
        check("O6 Overlay em automação = peso reduzido 5 (documentado)",
                o6.spyScore == 5 && o6.independentScore == 5, o6.spyScore + "");

        // ----- Bônus de idade (F2) -----
        MainActivity.AppRow a1 = app("com.exemplo.a1"); a1.installer = "com.android.packageinstaller";
        sign(a1, "a1"); a1.hiddenIcon = true; a1.firstInstall = NOW - 3L * 86400000L;
        MainActivity.classify(a1, platform, google, samsung); score(a1, "acc");
        MainActivity.AppRow a2 = app("com.exemplo.a2"); a2.installer = "com.android.packageinstaller";
        sign(a2, "a2"); a2.hiddenIcon = true;
        MainActivity.classify(a2, platform, google, samsung); score(a2, "acc");
        check("A1 Porta direta não dispara bônus de idade (sem dupla contagem)",
                a1.spyScore == 48 && a1.independentScore == 18 && a2.independentScore == 18
                        && MainActivity.contextualDeduction(Arrays.asList(a1)) == 1,
                a1.spyScore + "/" + a1.independentScore);
        MainActivity.AppRow a3 = app("com.exemplo.a3"); a3.installer = null; sign(a3, "a3");
        a3.bgLocation = true; a3.firstInstall = NOW - 3L * 86400000L;
        MainActivity.classify(a3, platform, google, samsung); score(a3, "overlay");
        check("A2 Parte independente ≥25 + recente = bônus +8 preservado",
                a3.spyScore == 48 && a3.independentScore == 48 && "Alto risco".equals(a3.riskCategory),
                a3.spyScore + "/" + a3.independentScore);

        // ----- Portas: predicado único (F3) -----
        MainActivity.AppRow d1 = app("com.terceiro.preload"); d1.systemFlag = true; d1.updatedSystem = true;
        d1.installer = "com.android.vending"; sign(d1, "d1");
        MainActivity.classify(d1, platform, google, samsung); score(d1, "acc");
        MainActivity.AppRow d2 = app("com.google.android.d2"); d2.systemFlag = true; d2.updatedSystem = true;
        d2.installer = "com.android.vending"; sign(d2, "gms00001");
        MainActivity.classify(d2, platform, google, samsung); score(d2, "acc");
        MainActivity.AppRow d3 = app("com.oem.puro"); d3.systemFlag = true; sign(d3, "d3");
        MainActivity.classify(d3, platform, google, samsung);
        MainActivity.AppRow d4 = app("com.exemplo.loja"); d4.installer = "com.android.vending"; sign(d4, "d4");
        MainActivity.classify(d4, platform, google, samsung);
        Map<String, MainActivity.AppRow> dm = new HashMap<>();
        for (MainActivity.AppRow x : Arrays.asList(d1, d2, d3, d4, fake)) dm.put(x.pkg, x);
        int cnt = MainActivity.countDirect(Arrays.asList(d1.pkg, d2.pkg, d3.pkg, d4.pkg, fake.pkg,
                "com.nao.identificado", "com.diego.guardiaoaparelho"), dm, "com.diego.guardiaoaparelho");
        check("D1 Sistema atualizado não confiável: porta deduz direto (não some)",
                MainActivity.countsAsDirectDoor(d1) && d1.directDoorPoints == 30 && d1.independentScore == 0,
                d1.directDoorPoints + "/" + d1.independentScore);
        check("D2 Confiável: porta não deduz direto e fica no independente (teto 9)",
                !MainActivity.countsAsDirectDoor(d2) && d2.directDoorPoints == 0 && d2.spyScore <= 9, "");
        check("D3 countDirect: atualizado+terceiro+inconsistente+não identificado contam; "
                + "confiável, sistema puro e o próprio app não", cnt == 4, "cnt=" + cnt);
        MainActivity.AppRow d5 = app("com.aurora.store"); d5.installer = "com.android.vending"; sign(d5, "d5");
        MainActivity.classify(d5, platform, google, samsung); score(d5, "installer");
        check("D4 Loja conhecida como instaladora: 3 pontos ficam no independente",
                d5.directDoorPoints == 0 && d5.independentScore == 3, d5.directDoorPoints + "/" + d5.independentScore);

        // ----- Origem desconhecida: componente só de serviços (F9) -----
        MainActivity.AppRow u4 = app("com.exemplo.servico"); u4.installer = null; sign(u4, "u4");
        u4.activityCount = 0; u4.serviceCount = 3;
        u4.requestedPerms.addAll(Arrays.asList("android.permission.QUERY_ALL_PACKAGES",
                "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"));
        MainActivity.classify(u4, platform, google, samsung); score(u4);
        check("U4 Só serviços + QUERY_ALL + bateria + origem desconhecida = Atenção 18",
                u4.originScored && u4.spyScore == 18 && "Atenção".equals(u4.riskCategory)
                        && MainActivity.contextualDeduction(Arrays.asList(u4)) == 1, u4.spyScore + "");
        MainActivity.AppRow u5 = app("com.exemplo.sohservico"); u5.installer = null; sign(u5, "u5");
        u5.activityCount = 0; u5.serviceCount = 2;
        MainActivity.classify(u5, platform, google, samsung); score(u5);
        check("U5 Só serviços sem sinais = informativo (sem penalidade injusta)",
                !u5.originScored && u5.spyScore == 0, u5.spyScore + "");

        // ----- Falhas de leitura -----
        MainActivity.AppRow rf = app("com.google.android.qualquer"); rf.installerReadFailed = true; sign(rf, "rf01");
        MainActivity.classify(rf, platform, google, samsung); score(rf);
        check("RF1 Falha ao ler instalador de app Google = não verificada, sem fraude, 0",
                !rf.identityInconsistent && "não verificada".equals(rf.originKind) && rf.spyScore == 0
                        && rf.identityUnverified, rf.classification);

        // ----- AppOps modo padrão (F8) -----
        MainActivity.AppRow op = app("com.exemplo.op"); op.grantedPerms.add("android.permission.SYSTEM_ALERT_WINDOW");
        MainActivity.AppRow op2 = app("com.exemplo.op2");
        check("F8 MODE_DEFAULT usa a permissão concedida; IGNORED/ERRORED = não",
                MainActivity.opAllowedFromMode(AppOpsManager.MODE_ALLOWED, op2, null)
                        && MainActivity.opAllowedFromMode(AppOpsManager.MODE_DEFAULT, op, "android.permission.SYSTEM_ALERT_WINDOW")
                        && !MainActivity.opAllowedFromMode(AppOpsManager.MODE_DEFAULT, op2, "android.permission.SYSTEM_ALERT_WINDOW")
                        && !MainActivity.opAllowedFromMode(AppOpsManager.MODE_DEFAULT, op, null)
                        && !MainActivity.opAllowedFromMode(AppOpsManager.MODE_IGNORED, op, "android.permission.SYSTEM_ALERT_WINDOW")
                        && !MainActivity.opAllowedFromMode(AppOpsManager.MODE_ERRORED, op, "android.permission.SYSTEM_ALERT_WINDOW"),
                "");

        // ----- computeScores: reprodução do aparelho real -----
        MainActivity.ScoreInput dev = new MainActivity.ScoreInput();
        dev.appsRead = 322; dev.lockSecure = true; dev.biometric = null; dev.patchMonths = 10;
        dev.adb = 0; dev.devOpts = 0; dev.vpn = null; dev.dnsMode = "hostname"; dev.bootState = true;
        dev.installersCounted = 2; dev.unknownOrigin = 4; dev.unknownScored = 0; dev.spyAttention = 7;
        List<MainActivity.AppRow> ua = new ArrayList<>();
        for (int i = 0; i < 71; i++) {
            MainActivity.AppRow x = app("com.u.a" + i); x.purpose = "produtividade";
            if (i < 25) x.trackers.add("Sentry");
            if (i < 28) x.grantedGroups.add("🆔 ID de publicidade");
            ua.add(x);
        }
        MainActivity.AppRow g = ua.get(0); g.trustedVendor = true; g.systemFlag = true; g.updatedSystem = true;
        g.bgLocation = true; g.unexpectedGroups.addAll(Arrays.asList("🎙️ Microfone", "📍 Localização", "💬 SMS", "📞 Telefone e chamadas"));
        MainActivity.AppRow vend = ua.get(1); vend.trustedVendor = true; vend.systemFlag = true; vend.updatedSystem = true;
        vend.unexpectedGroups.addAll(Arrays.asList("📷 Câmera", "📍 Localização"));
        MainActivity.AppRow sacc = ua.get(2); sacc.trustedVendor = true; sacc.systemFlag = true; sacc.updatedSystem = true;
        sacc.purpose = "desconhecida"; sacc.unexpectedGroups.addAll(Arrays.asList("📷 Câmera", "📞 Telefone e chamadas"));
        MainActivity.AppRow neon = ua.get(3); neon.bgLocation = true; neon.unexpectedGroups.add("📍 Localização"); neon.independentScore = 21;
        MainActivity.AppRow gpt = ua.get(4); gpt.unexpectedGroups.addAll(Arrays.asList("🎙️ Microfone", "📍 Localização")); gpt.independentScore = 12;
        MainActivity.AppRow aura = ua.get(5); aura.unexpectedGroups.addAll(Arrays.asList("🎙️ Microfone", "📍 Localização", "📞 Telefone e chamadas")); aura.independentScore = 18;
        MainActivity.AppRow inst = ua.get(6); inst.purpose = "desconhecida"; inst.unexpectedGroups.addAll(Arrays.asList("📷 Câmera", "🎙️ Microfone")); inst.independentScore = 14;
        MainActivity.AppRow tik = ua.get(7); tik.purpose = "desconhecida"; tik.unexpectedGroups.addAll(Arrays.asList("📷 Câmera", "🎙️ Microfone")); tik.independentScore = 14;
        dev.userApps = ua;
        MainActivity.ScoreResult sr = MainActivity.computeScores(dev);
        String originDetail = "";
        for (MainActivity.Check c : sr.checks) if (c.name.equals("Origem dos apps")) originDetail = c.detail;
        check("CS1 Segurança 75 reproduzida (patch 10, instaladores 2, contextual 5)",
                sr.security == 75 && sr.contextual == 5, sr.security + " " + sr.secDeductions);
        check("CS2 Privacidade 80 (M1+M2: incompatíveis 7→2; GMS 2º plano mantido)",
                sr.privacy == 80 && sr.incompatibleApps == 2 && sr.bgLocUnexpected == 2
                        && sr.appsWithTrackers == 25 && sr.adIdApps == 28,
                sr.privacy + " " + sr.privDeductions);
        check("CS3 Confiabilidade 87% (14/16), nota definitiva",
                sr.reliability == 87 && sr.measured == 14 && sr.totalChecks == 16
                        && sr.hasScore && !sr.provisional, sr.reliability + "");
        check("CS4 Origem mostra 'X desconhecidas (Y pontuaram)'",
                originDetail.startsWith("4 desconhecida(s) (0 pontuaram)"), originDetail);
        MainActivity.ScoreInput m3 = new MainActivity.ScoreInput();
        MainActivity.AppRow smsApp = app("com.exemplo.sms"); smsApp.purpose = "mensagens (SMS padrão)"; smsApp.bgLocation = true;
        MainActivity.AppRow socApp = app("com.exemplo.soc"); socApp.purpose = "social/mensagens"; socApp.bgLocation = true;
        MainActivity.AppRow mapApp = app("com.exemplo.map"); mapApp.purpose = "mapas/navegação"; mapApp.bgLocation = true;
        MainActivity.AppRow other = app("com.exemplo.other"); other.purpose = "jogo"; other.bgLocation = true;
        m3.userApps = new ArrayList<>(Arrays.asList(smsApp, socApp, mapApp, other));
        check("M3 Localização 2º plano: SMS padrão/social/mapas excluídos, jogo conta",
                MainActivity.computeScores(m3).bgLocUnexpected == 1, "");
        // Limites 60% / 85%
        MainActivity.ScoreInput th = new MainActivity.ScoreInput();
        th.lockSecure = true;
        MainActivity.ScoreResult t9 = MainActivity.computeScores(th);
        th.patchMonths = 1;
        MainActivity.ScoreResult t10 = MainActivity.computeScores(th);
        th.adb = 0; th.devOpts = 0; th.dnsMode = "off";
        MainActivity.ScoreResult t13 = MainActivity.computeScores(th);
        th.bootState = true;
        MainActivity.ScoreResult t14 = MainActivity.computeScores(th);
        check("TH Confiabilidade: 9/16=56 sem nota; 10/16=62 e 13/16=81 provisória; 14/16=87 definitiva",
                t9.reliability == 56 && !t9.hasScore && t10.reliability == 62 && t10.hasScore && t10.provisional
                        && t13.reliability == 81 && t13.provisional && t14.reliability == 87
                        && t14.hasScore && !t14.provisional,
                t9.reliability + "/" + t10.reliability + "/" + t13.reliability + "/" + t14.reliability);
        MainActivity.ScoreInput lf = new MainActivity.ScoreInput();
        lf.appsLoadFailed = true; lf.lockSecure = true; lf.biometric = true; lf.patchMonths = 0; lf.adb = 0;
        lf.devOpts = 0; lf.vpn = false; lf.dnsMode = "off"; lf.bootState = true;
        check("RF2 Falha do PackageManager = Sem nota", !MainActivity.computeScores(lf).hasScore, "");
        MainActivity.ScoreInput af = new MainActivity.ScoreInput();
        af.accVerified = false; af.accUser = 2; af.notifVerified = false; af.notifUser = 1;
        MainActivity.ScoreResult afr = MainActivity.computeScores(af);
        boolean accNv = false;
        for (MainActivity.Check c : afr.checks) if (c.name.equals("Acessibilidade")) accNv = !c.verified();
        check("RF3 Falha de leitura de acessibilidade/notificações: NÃO VERIFICADO, não vira seguro nem dedução inventada",
                accNv && afr.security == 100, afr.secDeductions.toString());
        MainActivity.ScoreInput ap = new MainActivity.ScoreInput();
        ap.installersCounted = 2; ap.appOpsFailures = 1;
        MainActivity.ScoreResult apr = MainActivity.computeScores(ap);
        boolean apNv = false;
        for (MainActivity.Check c : apr.checks) if (c.name.equals("Poderes especiais (AppOps)")) apNv = !c.verified();
        check("F10 Falha parcial do AppOps: instaladores medidos deduzem −10 e check NÃO VERIFICADO",
                apr.security == 90 && apNv && apr.secDeductions.get(0).contains("medição parcial"),
                apr.secDeductions.toString());
        MainActivity.ScoreInput fl = new MainActivity.ScoreInput();
        fl.lockSecure = false; fl.biometric = false; fl.patchMonths = 13; fl.adb = 1; fl.devOpts = 1;
        fl.accUser = 5; fl.adminUser = 2; fl.notifUser = 5; fl.installersCounted = 5;
        for (int i = 0; i < 3; i++) { MainActivity.AppRow h = app("com.h" + i); h.independentScore = 60; fl.userApps.add(h); }
        MainActivity.ScoreResult flr = MainActivity.computeScores(fl);
        check("CS5 Tetos por item e piso 0 (contextual teto 16)", flr.security == 0 && flr.contextual == 16,
                flr.security + " " + flr.contextual);

        // ----- Versão única + manifesto (F6) -----
        String mf = new String(Files.readAllBytes(Paths.get("app/AndroidManifest.xml")), "UTF-8");
        java.util.regex.Matcher pm = java.util.regex.Pattern
                .compile("<uses-permission[^>]*android:name=\"([^\"]+)\"").matcher(mf);
        List<String> perms = new ArrayList<>();
        while (pm.find()) perms.add(pm.group(1));
        String src = new String(Files.readAllBytes(Paths.get(
                "app/src/com/diego/guardiaoaparelho/MainActivity.java")), "UTF-8");
        check("MV Versão única 4.2.3 (código 9), só QUERY_ALL_PACKAGES, sem 'v4.1' fixo",
                mf.contains("android:versionName=\"" + MainActivity.VERSION + "\"")
                        && mf.contains("android:versionCode=\"9\"") && "4.2.3".equals(MainActivity.VERSION)
                        && perms.equals(Arrays.asList("android.permission.QUERY_ALL_PACKAGES"))
                        && !src.contains("Aparelho v4.1") && !src.contains("TXT (v4.2)"),
                perms.toString());

        System.out.println("\n" + passed + " passaram, " + failed + " falharam");
        if (failed > 0) System.exit(1);
    }
}
