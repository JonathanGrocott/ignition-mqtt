plugins {
    `java-library`
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

val modlImplementation by configurations.creating

dependencies {
    api(project(":mqtt-common"))

    compileOnly("com.inductiveautomation.ignitionsdk:ignition-common:8.3.0")
    compileOnly("com.inductiveautomation.ignitionsdk:gateway-api:8.3.0")

    // MQTT client for SparkplugB publishers
    implementation("org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5")
    modlImplementation("org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5")

    // Resolve the same libraries for compilation and the module staging task.
    // Ignition supplies logging. Keep the logging backend out of the archive.
    for (target in listOf("implementation", modlImplementation.name)) {
        add(target, "org.eclipse.tahu:tahu-core:1.0.14") {
            exclude(group = "ch.qos.logback")
            exclude(group = "org.slf4j")
        }
        add(target, "com.fasterxml.jackson.core:jackson-databind:2.18.13")
        add(target, "org.apache.commons:commons-lang3:3.18.0")
    }

    compileOnly("org.slf4j:slf4j-api:1.7.36")
    compileOnly("com.google.code.gson:gson:2.10.1")
}
