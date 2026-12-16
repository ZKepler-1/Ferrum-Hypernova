plugins {
    id("net.fabricmc.fabric-loom") version "1.19.7"
    id("maven-publish")
}

val modVersion = providers.gradleProperty("mod_version").get()
val mcVersion = providers.gradleProperty("minecraft_version").get()
version = "$modVersion+mc$mcVersion-fabric"
group = providers.gradleProperty("maven_group").get()

base {
    archivesName.set(providers.gradleProperty("archives_base_name").get())
}

repositories {
    maven("https://maven-central.storage-download.googleapis.com/maven2/") {
        name = "GoogleMavenCentralMirror"
    }
    mavenCentral()
    maven("https://maven.terraformersmc.com/releases/") {
        name = "TerraformersMC"
    }
}

loom {
    splitEnvironmentSourceSets()
    accessWidenerPath.set(file("src/main/resources/ferrum.accesswidener"))

    mods {
        create("ferrum") {
            sourceSet(sourceSets.main.get())
            sourceSet(sourceSets.getByName("client"))
        }
    }
}

sourceSets {
    named("main") {
        java.srcDir("src/fabric/main/java")
        resources.srcDir("src/fabric/main/resources")
    }
    named("client") {
        java.srcDir("src/fabric/client/java")
        resources.srcDir("src/fabric/client/resources")
    }
}

loom {

    runs {
        named("client") {
            vmArgs("--enable-native-access=ALL-UNNAMED")
            val jfrOut = System.getenv("FERRUM_JFR_OUT")
            if (!jfrOut.isNullOrBlank()) {
                vmArgs("-XX:StartFlightRecording=filename=$jfrOut,settings=profile,dumponexit=true")
            }
            val extraJvm = System.getenv("FERRUM_JVM_ARGS")
            if (!extraJvm.isNullOrBlank()) {
                vmArgs(extraJvm.split(" ").filter { it.isNotBlank() })
            }
        }
        named("server") {
            vmArgs("--enable-native-access=ALL-UNNAMED")
            val jfrOut = System.getenv("FERRUM_JFR_OUT")
            if (!jfrOut.isNullOrBlank()) {
                vmArgs("-XX:StartFlightRecording=filename=$jfrOut,settings=profile,dumponexit=true")
            }
            val extraJvm = System.getenv("FERRUM_JVM_ARGS")
            if (!extraJvm.isNullOrBlank()) {
                vmArgs(extraJvm.split(" ").filter { it.isNotBlank() })
            }
        }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:${providers.gradleProperty("minecraft_version").get()}")
    implementation("net.fabricmc:fabric-loader:${providers.gradleProperty("loader_version").get()}")
    implementation("net.fabricmc.fabric-api:fabric-api:${providers.gradleProperty("fabric_api_version").get()}")
    "clientCompileOnly"("com.terraformersmc:modmenu:${providers.gradleProperty("modmenu_version").get()}") {
        isTransitive = false
    }

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.processResources {
    val modVer = providers.gradleProperty("mod_version").get()
    inputs.property("version", modVer)
    filesMatching("fabric.mod.json") {
        expand("version" to modVer)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
    options.encoding = "UTF-8"
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    testLogging {
        showStandardStreams = true
        events("passed", "failed", "skipped")
    }
}

java {
    withSourcesJar()
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

tasks.jar {
    val archiveBaseName = base.archivesName.get()
    from("LICENSE") {
        rename { "${it}_$archiveBaseName" }
    }
}

val pureJavaJar = tasks.register<Jar>("pureJavaJar") {
    group = "build"
    description = "Builds a pure-Java Fabric mod JAR without bundled native libraries (100% Java fallback)."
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
