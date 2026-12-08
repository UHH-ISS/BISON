import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    kotlin("jvm") version "1.9.0"
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("cafe.cryptography:curve25519-elisabeth:0.1.0")
    implementation("com.nimbusds:oauth2-oidc-sdk:11.23")
}

sourceSets {
    main {
        kotlin.srcDirs("src/main/kotlin", "../bison-oprf/src/main/kotlin")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

tasks.withType<KotlinCompile>().configureEach {
    kotlinOptions.jvmTarget = "1.8"
}

dependencyLocking {
    lockAllConfigurations()
}

tasks.register<Copy>("copyRuntimeDependencies") {
    from(configurations.runtimeClasspath)
    into(layout.buildDirectory.dir("runtime"))
}
