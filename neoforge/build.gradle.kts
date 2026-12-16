plugins {
    id("java-library")
    id("net.neoforged.moddev") version "2.0.150"
}

val modVersion = rootProject.providers.gradleProperty("mod_version").get()
val mcVersion = rootProject.providers.gradleProperty("minecraft_version").get()
val archiveBase = rootProject.providers.gradleProperty("archives_base_name").get()

version = "$modVersion+mc$mcVersion-neoforge"
group = rootProject.providers.gradleProperty("maven_group").get()

base {
    archivesName.set(archiveBase)
}

repositories {
    maven("https://maven.neoforged.net/releases/") {
        name = "NeoForged"
    }
    maven("https://maven-central.storage-download.googleapis.com/maven2/") {
        name = "GoogleMavenCentralMirror"
    }
    mavenCentral()
}

abstract class GenerateAccessTransformerTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val inputFile: RegularFileProperty

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    @TaskAction
    fun generate() {
        val src = inputFile.get().asFile
        val dst = outputFile.get().asFile
        dst.parentFile.mkdirs()
        val out = StringBuilder("# Auto-generated from src/main/resources/ferrum.accesswidener — do not edit manually\n")
        src.readLines(Charsets.UTF_8).forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("accessWidener")) return@forEach
            val parts = line.split(Regex("\\s+"))
            if (parts.size < 3) return@forEach
            val access = parts[0]
            val kind = parts[1]
            val owner = parts[2].replace('/', '.')
            val modifier = when (access) {
                "accessible" -> "public"
                "extendable" -> "public-f"
                "mutable" -> "public-f"
                else -> "public"
            }
            when (kind) {
                "class" -> out.append("$modifier $owner\n")
                "field" -> if (parts.size >= 4) out.append("$modifier $owner ${parts[3]}\n")
                "method" -> if (parts.size >= 5) out.append("$modifier $owner ${parts[3]}${parts[4]}\n")
            }
        }
        val next = out.toString()
        if (!dst.exists() || dst.readText(Charsets.UTF_8) != next) {
            dst.writeText(next, Charsets.UTF_8)
        }
    }
}

// Automatically convert single-source-of-truth Fabric Access Widener into NeoForge Access Transformer
val awFile = rootProject.layout.projectDirectory.file("src/main/resources/ferrum.accesswidener")
val generatedAtDir = layout.buildDirectory.dir("generated/neoforge-at")
val generatedAtFile = generatedAtDir.map { it.file("META-INF/accesstransformer.cfg") }

val generateAccessTransformer = tasks.register<GenerateAccessTransformerTask>("generateAccessTransformer") {
    group = "build"
    description = "Generates NeoForge META-INF/accesstransformer.cfg from src/main/resources/ferrum.accesswidener."
    inputFile.set(awFile)
    outputFile.set(generatedAtFile)
}

neoForge {
    version = rootProject.providers.gradleProperty("neoforge_version").get()
    accessTransformers.from(generateAccessTransformer.map { it.outputs.files.singleFile })

    mods {
        create("ferrum") {
            sourceSet(sourceSets.main.get())
        }
    }

    runs {
        create("client") {
            client()
            jvmArguments.add("--enable-native-access=ALL-UNNAMED")
            gameDirectory.set(file("run-client"))
        }
        create("server") {
            server()
            jvmArguments.add("--enable-native-access=ALL-UNNAMED")
            programArgument("--nogui")
            gameDirectory.set(file("run-server"))
        }
    }
}

sourceSets {
    named("main") {
        java.srcDir(rootProject.file("src/main/java"))
        java.srcDir(rootProject.file("src/client/java"))
        resources.srcDir(rootProject.file("src/main/resources"))
        resources.srcDir(rootProject.file("src/client/resources"))
        resources.srcDir(generatedAtDir)
    }
}

tasks.named("createMinecraftArtifacts") {
    dependsOn(generateAccessTransformer)
}

tasks.named("processResources") {
    dependsOn(generateAccessTransformer)
}

tasks.matching { it.name == "sourcesJar" }.configureEach {
    dependsOn(generateAccessTransformer)
}

java {
    withSourcesJar()
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
    options.encoding = "UTF-8"
}

tasks.withType<net.neoforged.nfrtgradle.NeoFormRuntimeTask>().configureEach {
    javaExecutable.set(
        javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) }
            .map { it.executablePath.asFile.absolutePath }
    )
}

tasks.processResources {
    val props = mapOf(
        "version" to modVersion,
        "mc_version" to mcVersion
    )
    inputs.properties(props)
    exclude("ferrum.accesswidener")
    filesMatching("META-INF/neoforge.mods.toml") {
        expand(props)
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.jar {
    val renamedLicense = "LICENSE_$archiveBase"
    from(rootProject.file("LICENSE")) {
        rename("LICENSE", renamedLicense)
    }
}

val pureJavaJar = tasks.register<Jar>("pureJavaJar") {
    group = "build"
    description = "Builds a pure-Java NeoForge mod JAR without bundled native libraries."
    archiveClassifier.set("purejava")
    dependsOn(tasks.jar)
    from(tasks.jar.map { zipTree(it.archiveFile) }) {
        exclude("natives/**")
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.named("assemble") {
    dependsOn(pureJavaJar)
}
