import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.FramesComputationMode
import com.android.build.api.instrumentation.InstrumentationParameters
import com.android.build.api.instrumentation.InstrumentationScope
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// When YouTube changes something: a new version from https://github.com/TeamNewPipe/NewPipeExtractor/releases
// and build-apk.bat again.
val newpipe = "v0.27.0"
val media3 = "1.10.1"

android {
    namespace = "it.rokidyoutube"
    compileSdk = 36

    defaultConfig {
        applicationId = "it.rokidyoutube"
        // Rokid Glasses: YodaOS-Sprite on Android 12 (API 32).
        minSdk = 28
        targetSdk = 36
        versionCode = 3
        versionName = "1.2.0"
        buildConfigField("String", "NEWPIPE_VERSION", "\"$newpipe\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // App installed by hand (sideload): signed with the debug key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        // NewPipeExtractor 0.27 requires Java 17.
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf("META-INF/*.md", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/DEPENDENCIES")
    }

    lint {
        // Media3: many classes are marked "UnstableApi"; using them is a deliberate choice.
        disable += "UnsafeOptInUsageError"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all { test ->
            // Tests against the real network (YouTube): -PnetworkTests=1
            providers.gradleProperty("networkTests").orNull?.let { test.systemProperty("networkTests", it) }
            test.testLogging { showStandardStreams = true }
        }
    }
}

/**
 * Android 12 (the glasses) lacks some Java methods that NewPipeExtractor uses:
 * URLDecoder.decode(String, Charset) and URLEncoder.encode(String, Charset) only exist from
 * Android 13. At build time the calls inside the libraries are redirected to
 * it.rokidyoutube.compat.Compat, which does the same thing with the methods available.
 * To check an APK: tools\check_api.py (build-apk.ps1 runs it).
 */
abstract class AndroidCompat : AsmClassVisitorFactory<InstrumentationParameters.None> {
    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor =
        object : ClassVisitor(Opcodes.ASM9, nextClassVisitor) {
            override fun visitMethod(access: Int, name: String?, descriptor: String?, signature: String?, exceptions: Array<out String>?): MethodVisitor {
                val mv = super.visitMethod(access, name, descriptor, signature, exceptions)
                return object : MethodVisitor(Opcodes.ASM9, mv) {
                    override fun visitMethodInsn(opcode: Int, owner: String, name: String, descriptor: String, isInterface: Boolean) {
                        val to = when ("$owner.$name$descriptor") {
                            "java/net/URLDecoder.decode(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String;" ->
                                "urlDecode" to "(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String;"
                            "java/net/URLEncoder.encode(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String;" ->
                                "urlEncode" to "(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String;"
                            "java/math/BigInteger.intValueExact()I" ->
                                "intValueExact" to "(Ljava/math/BigInteger;)I"
                            else -> null
                        }
                        if (to != null) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, "it/rokidyoutube/compat/Compat", to.first, to.second, false)
                        } else {
                            super.visitMethodInsn(opcode, owner, name, descriptor, isInterface)
                        }
                    }
                }
            }
        }

    override fun isInstrumentable(classData: ClassData): Boolean {
        val c = classData.className
        return c.startsWith("org.schabi.newpipe.") || c.startsWith("org.mozilla.") || c.startsWith("org.jsoup.") ||
            c.startsWith("com.grack.nanojson.")
    }
}

androidComponents {
    // -PnoCompat: APK without the fix, only to reproduce the problem on an Android 12 emulator.
    val enabled = !project.hasProperty("noCompat")
    onVariants { variant ->
        if (enabled) {
            variant.instrumentation.transformClassesWith(AndroidCompat::class.java, InstrumentationScope.ALL) {}
            variant.instrumentation.setAsmFramesComputationMode(FramesComputationMode.COPY_FRAMES)
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Stream extraction and search, with no API key (the same engine as the NewPipe app).
    implementation("com.github.TeamNewPipe:NewPipeExtractor:$newpipe")
    // Player: hardware decoding, DASH (separate video and audio) and HLS (live streams).
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    testImplementation("junit:junit:4.13.2")
    // The real org.json for tests on the PC (the one in android.jar is empty in tests).
    testImplementation("org.json:json:20240303")
}
