plugins {
    id("flipper.multiplatform")
}

kotlin {
    sourceSets.commonMain.dependencies {
        api(projects.components.bridge.feature.oncall.api)

        implementation(projects.components.core.wrapper)

        implementation(libs.kotlin.coroutines)
    }
}
