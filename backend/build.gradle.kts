plugins {
    kotlin("jvm") version "2.0.21"
    application
}

repositories { mavenCentral() }

dependencies {
    runtimeOnly("com.h2database:h2:2.2.224")
}

application { mainClass.set("no.bekk.matkassen.MainKt") }

