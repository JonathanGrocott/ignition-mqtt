// Keep the module plugin's build-only dependencies separate from the Ignition SDK.
buildscript {
    dependencies {
        constraints {
            add("classpath", "com.google.guava:guava:33.8.0-jre")
            add("classpath", "commons-io:commons-io:2.18.0")
            add("classpath", "com.squareup.okio:okio:1.17.6")
            add("classpath", "org.apache.commons:commons-lang3:3.18.0")
        }
    }
}

plugins {
    id("io.ia.sdk.modl") version "0.5.0" apply false
}

group = "com.inductiveautomation.ignition.examples"
version = "1.1.7"

allprojects {
    version = rootProject.version
}

subprojects {
    apply(plugin = "java-library")
    
    repositories {
        mavenCentral()
        maven {
            url = uri("https://nexus.inductiveautomation.com/repository/public")
        }
    }
}
