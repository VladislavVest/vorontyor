import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val build = (findProperty("buildNumber") as String?)?.toInt() ?: 1
val test = findProperty("testBuild") == "true"
// Пробы для Play Защиты: novpn = без своего VPN, android = под новый Android, clean = под новый Android и без VPN, установки обновлений и копирования пароля. Ставятся рядом, обновлений не ищут.
// Под новый Android, но убрано только одно: novpn36 = свой VPN, noupdate = установка обновлений, nocopy = копирование пароля и проверка разрешения на вайфай.
val probe = findProperty("probe") as String? ?: ""
// Имя придумал vlad 31.12 (Карл и «кар»), раньше был «Воронтёр». Репозиторий, пакет и адрес ссылки остались прежними, иначе сломаются обновления. Меняется здесь, больше нигде не написано.
val appTitle = "KAR-L"
// Копия для мамы, просил vlad 31.12: старый targetSdk, поэтому вайфай ворон включает и переключает сам, а сломанный VPN выключает без вопроса (Mode.auto).
// Личная: ставится руками рядом с обычной, обновлений не ищет, в выпуски не идёт.
val mama = findProperty("mama") == "true"

android {
    namespace = "com.vladislavvest.netcrow"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.vladislavvest.netcrow"
        minSdk = 26
        // 36: на сборки с targetSdk 28 Play Защита пишет «Вредоносное приложение». Цена: Android 10 и новее не даёт программе самой включать вайфай, это делает человек (Phone.canSwitch).
        // Прежний вариант: -PoldTarget=true, код под него весь на месте.
        targetSdk = if (probe == "novpn" || mama || findProperty("oldTarget") == "true") 28 else 36
        versionCode = build
        versionName = (findProperty("versionName") as String? ?: "0.1.1") + if (test) " (тест $build)" else ""
        if (test) applicationIdSuffix = ".test"
        if (mama) { applicationIdSuffix = ".mama"; versionNameSuffix = " для мамы" }
        buildConfigField("boolean", "MAMA", "$mama")
        if (probe.isNotEmpty()) { applicationIdSuffix = ".proba.$probe"; versionNameSuffix = " (проба)" }
        buildConfigField("boolean", "OWN_VPN", "${probe !in listOf("novpn", "novpn36", "clean")}")
        buildConfigField("boolean", "CAN_UPDATE", "${!mama && probe !in listOf("noupdate", "clean")}")
        buildConfigField("boolean", "CAN_COPY", "${probe !in listOf("nocopy", "clean")}")
        buildConfigField("boolean", "TEST_BUILD", "$test")
        // день сборки: если часы телефона раньше, они точно сбиты
        buildConfigField("long", "BUILT", "${System.currentTimeMillis() / 86_400_000 * 86_400_000}L")
        // ссылка «для мамы»: у тестовой и обычной сборки свои, чтобы каждая открывала свою. Страница и разрешение лежат в VladislavVest.github.io
        val linkPath = if (probe.isNotEmpty()) "/voron/proba/" else if (test) "/voron/test/" else "/voron/"
        manifestPlaceholders["linkPath"] = linkPath
        buildConfigField("String", "LINK", "\"https://vladislavvest.github.io$linkPath\"")
        // откуда брать обновления; пусто = обновления выключены
        buildConfigField("String", "UPDATE_REPO", if (probe.isEmpty() && !mama) "\"VladislavVest/vorontyor\"" else "\"\"")
        resValue("string", "app_name", when (probe) { "novpn" -> "Проба А"; "android" -> "Проба Б"; "clean" -> "Проба В"; "novpn36" -> "Проба Г"; "noupdate" -> "Проба Д"; "nocopy" -> "Проба Е"; else -> appTitle })
    }
    signingConfigs {
        create("release") {
            val ks = System.getenv("KEYSTORE_FILE")
            if (ks != null && file(ks).exists()) {
                storeFile = file(ks)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "crowbox"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            val rel = signingConfigs.getByName("release")
            signingConfig = if (rel.storeFile != null) rel else signingConfigs.getByName("debug")
        }
    }
    if (probe.isNotEmpty()) sourceSets.getByName("release").manifest.srcFile("probe/$probe.xml")
    buildFeatures.buildConfig = true
    lint { checkReleaseBuilds = false }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
            it.maxParallelForks = 1
            for (p in listOf("https.proxyHost", "https.proxyPort", "http.nonProxyHosts")) System.getProperty(p)?.let { v -> it.systemProperty(p, v) }
        }
    }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
}
