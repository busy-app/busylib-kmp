import co.touchlab.skie.configuration.DefaultArgumentInterop
import co.touchlab.skie.configuration.EnumInterop
import co.touchlab.skie.configuration.FlowInterop
import co.touchlab.skie.configuration.FunctionInterop
import co.touchlab.skie.configuration.SealedInterop
import co.touchlab.skie.configuration.SuspendInterop
import net.flipper.Config.CURRENT_FLAVOR_TYPE
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework
import org.jetbrains.kotlin.konan.target.Family
import ru.astrainteractive.gradle.property.api.secretProperty
import ru.astrainteractive.gradleplugin.property.util.stringOrNull

plugins {
    id("flipper.multiplatform")
    id("flipper.metro-multiplatform")
    id("org.jetbrains.kotlin.plugin.serialization")
    alias(libs.plugins.skie)
}

skie {
    features {
        coroutinesInterop.set(true)
        group {
            SuspendInterop.Enabled(true)
            SealedInterop.Enabled(true)
            EnumInterop.Enabled(true)
            FlowInterop.Enabled(false)
            DefaultArgumentInterop.Enabled(false)
            FunctionInterop.FileScopeConversion.Enabled(false)
        }
    }
}

kotlin {
    sourceSets.commonMain.dependencies {
        implementation(projects.components.core.di)
        implementation(projects.components.core.ktx)
        implementation(projects.components.core.ktor)
        api(projects.components.core.buildkonfig)
        api(projects.components.core.log)
        api(projects.components.core.systrace)
        api(projects.components.core.network)
        api(projects.components.core.wrapper)
        api(projects.components.principal.api)
        api(projects.components.cloud.api)
        api(projects.components.core.data)

        implementation(projects.components.cloud.barsws.api)
        implementation(projects.components.cloud.barsws.impl)
        implementation(projects.components.cloud.rest.api)
        implementation(projects.components.cloud.rest.impl)

        implementation(projects.components.bridge.lanmonitor.api)

        api(projects.components.bridge.config.api)
        implementation(projects.components.bridge.config.impl)
        implementation(projects.components.bridge.config.internal)
        implementation(projects.components.bridge.connectionbuilder.api)
        implementation(projects.components.bridge.connectionbuilder.impl)
        implementation(projects.components.bridge.device.bsb.api)
        implementation(projects.components.bridge.device.bsb.impl)
        api(projects.components.tools.firmwareUpdate.api)
        implementation(projects.components.tools.firmwareUpdate.impl)
        api(projects.components.bridge.device.common.api)
        api(projects.components.bridge.feature.battery.api)
        implementation(projects.components.bridge.feature.battery.impl)
        implementation(projects.components.bridge.feature.common.api)
        api(projects.components.bridge.feature.firmwareUpdate.api)
        implementation(projects.components.bridge.feature.firmwareUpdate.impl)
        api(projects.components.bridge.feature.info.api)
        implementation(projects.components.bridge.feature.info.impl)
        api(projects.components.bridge.feature.link.api)
        implementation(projects.components.bridge.feature.link.impl)
        api(projects.components.bridge.feature.provider.api)
        implementation(projects.components.bridge.feature.provider.impl)
        implementation(projects.components.bridge.feature.rpc.api)
        implementation(projects.components.bridge.feature.rpc.impl)
        implementation(projects.components.bridge.feature.hardwareId.api)
        implementation(projects.components.bridge.feature.hardwareId.impl)
        api(projects.components.bridge.feature.telemetry.api)
        implementation(projects.components.bridge.feature.telemetry.impl)
        implementation(projects.components.bridge.feature.storage.api)
        implementation(projects.components.bridge.feature.storage.impl)
        api(projects.components.bridge.feature.screenStreaming.api)
        implementation(projects.components.bridge.feature.screenStreaming.impl)
        implementation(projects.components.bridge.feature.sync.impl)
        api(projects.components.bridge.feature.wifi.api)
        implementation(projects.components.bridge.feature.wifi.impl)
        api(projects.components.bridge.feature.ble.api)
        implementation(projects.components.bridge.feature.ble.impl)
        api(projects.components.bridge.feature.settings.api)
        implementation(projects.components.bridge.feature.settings.impl)
        api(projects.components.bridge.feature.timezone.api)
        implementation(projects.components.bridge.feature.timezone.impl)
        api(projects.components.bridge.orchestrator.api)
        implementation(projects.components.bridge.orchestrator.impl)
        implementation(projects.components.bridge.orchestrator.internal)
        api(projects.components.bridge.service.api)
        implementation(projects.components.bridge.service.impl)
        api(projects.components.bridge.feature.events.api)
        implementation(projects.components.bridge.feature.events.impl)
        api(projects.components.bridge.feature.oncall.api)
        implementation(projects.components.bridge.feature.oncall.impl)
        api(projects.components.bridge.feature.smarthome.api)
        implementation(projects.components.bridge.feature.smarthome.impl)
        api(projects.components.bridge.feature.finishSetup.api)
        implementation(projects.components.bridge.feature.finishSetup.impl)
        api(projects.components.bridge.feature.about.api)
        implementation(projects.components.bridge.feature.about.impl)
        api(projects.components.bridge.feature.timer.api)
        implementation(projects.components.bridge.feature.timer.impl)
        api(projects.components.bridge.feature.drawTool.api)
        implementation(projects.components.bridge.feature.drawTool.impl)

        implementation(projects.components.bridge.transport.ble.api)
        implementation(projects.components.bridge.transport.common.api)
        implementation(projects.components.bridge.transport.common.impl)
        implementation(projects.components.bridge.transport.mock.api)
        implementation(projects.components.bridge.transport.tcp.cloud.api)
        implementation(projects.components.bridge.transport.combined.api)
        implementation(projects.components.bridge.transport.combined.impl)
        if (CURRENT_FLAVOR_TYPE.isMockEnabled) {
            implementation(projects.components.bridge.transport.mock.impl)
        }
        implementation(projects.components.bridge.transport.tcp.cloud.impl)
        implementation(projects.components.bridge.transport.tcp.lan.api)
        implementation(projects.components.bridge.transportconfigbuilder.api)
        implementation(projects.components.bridge.transportconfigbuilder.impl)

        implementation(projects.components.watchers.api)
        implementation(projects.components.watchers.changename)
        implementation(projects.components.watchers.busybaraccess)
        implementation(projects.components.watchers.provisioning)

        api(projects.components.tools.multistream.api)
        implementation(projects.components.tools.multistream.impl)

        api(projects.components.tools.drawtool.api)
        implementation(projects.components.tools.drawtool.impl)

        api(projects.components.tools.debug.api)
        implementation(projects.components.tools.debug.impl)

        api(projects.components.eventbus.api)
        implementation(projects.components.eventbus.internal)
        implementation(projects.components.eventbus.impl)

        implementation(libs.kotlin.coroutines)
        implementation(libs.ktor.client.core)

        implementation(libs.settings)
        implementation(libs.settings.observable)
        implementation(libs.settings.coroutines)
    }
    sourceSets.androidMain.dependencies {
        api(projects.components.bridge.device.firstpair.connection.api)
        implementation(projects.components.bridge.device.firstpair.connection.impl)
        implementation(projects.components.bridge.transport.ble.impl)
        implementation(libs.ble.client)
    }
    sourceSets.jvmMain.dependencies {
        implementation(projects.components.watchers.desktop)
        implementation(projects.components.bridge.transport.tcp.lan.impl)
        implementation(projects.components.bridge.lanmonitor.impl)

        api(projects.components.tools.oncall.api)
        implementation(projects.components.tools.oncall.impl)
    }
}

kotlin {
    if (!appleEnabled) return@kotlin
    val xcFramework = XCFramework("BusyLibKMP")
    targets
        .filterIsInstance<KotlinNativeTarget>()
        .filter {
            it.konanTarget.family == Family.IOS || it.konanTarget.family == Family.OSX
        }
        .forEach { target ->
            target.binaries.framework {
                baseName = "BusyLibKMP"
                isStatic = false

                binaryOption("bundleId", "net.flipper.busylib")

                export(projects.components.principal.api)
                export(projects.components.cloud.api)
                export(projects.components.bridge.config.api)
                export(projects.components.bridge.device.common.api)
                export(projects.components.tools.firmwareUpdate.api)
                export(projects.components.bridge.feature.battery.api)
                export(projects.components.bridge.feature.firmwareUpdate.api)
                export(projects.components.bridge.feature.info.api)
                export(projects.components.bridge.feature.link.api)
                export(projects.components.bridge.feature.provider.api)
                export(projects.components.bridge.feature.screenStreaming.api)
                export(projects.components.bridge.feature.wifi.api)
                export(projects.components.bridge.feature.settings.api)
                export(projects.components.bridge.feature.telemetry.api)
                export(projects.components.bridge.feature.about.api)
                export(projects.components.bridge.feature.timer.api)
                export(projects.components.bridge.feature.drawTool.api)
                export(projects.components.tools.drawtool.api)
                export(projects.components.tools.debug.api)
                export(projects.components.bridge.orchestrator.api)
                export(projects.components.bridge.service.api)
                export(projects.components.eventbus.api)
                export(projects.components.core.buildkonfig)
                export(projects.components.core.log)
                export(projects.components.core.systrace)

                xcFramework.add(this)
            }
        }

    sourceSets.appleMain {
        if (CURRENT_FLAVOR_TYPE.isMockEnabled) {
            kotlin.srcDir("src/appleMainMock/kotlin")
        }
    }
    sourceSets.iosMain.dependencies {
        implementation(projects.components.bridge.transport.ble.impl)
    }
    if (macOSEnabled) {
        sourceSets.macosMain.dependencies {
            implementation(projects.components.bridge.transport.tcp.lan.impl)

            api(projects.components.tools.oncall.api)
            implementation(projects.components.tools.oncall.impl)

            implementation(projects.components.watchers.desktop)
            implementation(projects.components.bridge.lanmonitor.impl)
        }
    }
}

val zipXCFrameworkDebug by tasks.registering(Exec::class) {
    group = "publishing"
    description = "Creates a ZIP archive of the debug XCFramework (preserving symlinks)"

    dependsOn("assembleBusyLibKMPDebugXCFramework")

    if (!appleEnabled) {
        logger.error("Can't execute zipXCFrameworkDebug as apple isn't enabled")
        return@registering
    }

    val xcframeworkDir = layout.buildDirectory.dir("XCFrameworks/debug")
    val outputDir = layout.buildDirectory.dir("xcframework-zips")
    val outputFile = outputDir.map { it.file("BusyLibKMP-debug.xcframework.zip") }

    inputs.dir(xcframeworkDir)
    outputs.file(outputFile)

    doFirst {
        outputDir.get().asFile.mkdirs()
    }

    workingDir(xcframeworkDir)
    commandLine(
        "ditto",
        "-c",
        "-k",
        "--sequesterRsrc",
        "--keepParent",
        "BusyLibKMP.xcframework",
        outputFile.get().asFile.absolutePath
    )
}

val zipXCFrameworkRelease by tasks.registering(Exec::class) {
    group = "publishing"
    description = "Creates a ZIP archive of the release XCFramework (preserving symlinks)"

    dependsOn("assembleBusyLibKMPReleaseXCFramework")

    if (!appleEnabled) {
        logger.error("Can't execute zipXCFrameworkDebug as apple isn't enabled")
        return@registering
    }

    val xcframeworkDir = layout.buildDirectory.dir("XCFrameworks/release")
    val outputDir = layout.buildDirectory.dir("xcframework-zips")
    val outputFile = outputDir.map { it.file("BusyLibKMP-release.xcframework.zip") }

    inputs.dir(xcframeworkDir)
    outputs.file(outputFile)

    doFirst {
        outputDir.get().asFile.mkdirs()
    }

    workingDir(xcframeworkDir)
    commandLine(
        "ditto",
        "-c",
        "-k",
        "--sequesterRsrc",
        "--keepParent",
        "BusyLibKMP.xcframework",
        outputFile.get().asFile.absolutePath
    )
}

// Don't just use Copy task
// We need to preserve symlinks
val copyXCFrameworkDebug by tasks.registering(Exec::class) {
    group = "publishing"
    description = "Copies the debug XCFramework into the iOS project"

    if (!appleEnabled) {
        logger.error("Can't execute zipXCFrameworkDebug as apple isn't enabled")
        return@registering
    }

    dependsOn(zipXCFrameworkDebug)

    val bridgeFolder = secretProperty("flipper.iosProjectBridgeAbsolutePath")
        .stringOrNull
        ?.let(::File)

    require(bridgeFolder != null) {
        "Couldn't copy debug framework into iOS project, flipper.iosProjectBridgeAbsolutePath is not set"
    }

    val xcodeFolder = secretProperty("flipper.iosProjectAbsolutePath")
        .stringOrNull
        ?.let(::File)

    require(xcodeFolder != null) {
        "Couldn't copy debug framework into iOS project, flipper.iosProjectAbsolutePath is not set"
    }

    val source = layout.buildDirectory.asFile.get()
        .resolve("XCFrameworks")
        .resolve("debug")
        .resolve("BusyLibKMP.xcframework")

    val destination = bridgeFolder.resolve("BusyLibKMP.xcframework")

    // Gradle up-to-date checking is intentional: if the xcframework hasn't changed,
    // there is no need to run xcodebuild clean or -resolvePackageDependencies either.
    inputs.dir(source)
    outputs.dir(destination)

    doLast {
        logger.lifecycle("Copied BusyLibKMP.xcframework to ${destination.absolutePath}")
    }

    // Order matters: xcodebuild validates local binary targets (including xcframeworks)
    // before executing ANY operation, even "clean". If the xcframework is missing at
    // that point, xcodebuild fails with "does not contain a binary artifact".
    // So we must copy the new xcframework first, then clean, then resolve.
    workingDir(xcodeFolder)
    commandLine(
        "bash",
        "-c",
        """rm -rf "$1" && ditto "$2" "$1" && xcodebuild clean && xcodebuild -resolvePackageDependencies""",
        "bash", // $0 (program name placeholder required by bash -c positional parameter convention)
        destination.absolutePath, // $1
        source.absolutePath // $2
    )
}

// Configure publishing to include the XCFramework zip files
publishing {
    publications {
        if (!appleEnabled) {
            logger.error("Can't execute zipXCFrameworkDebug as apple isn't enabled")
            return@publications
        }
        // Add XCFramework debug zip as an artifact
        create<MavenPublication>("xcframeworkDebug") {
            artifactId = "${project.name}-xcframework-debug"

            artifact(
                layout.buildDirectory.file("xcframework-zips/BusyLibKMP-debug.xcframework.zip")
            ) {
                builtBy(zipXCFrameworkDebug)
            }
        }

        // Add XCFramework release zip as an artifact
        create<MavenPublication>("xcframeworkRelease") {
            artifactId = "${project.name}-xcframework-release"

            artifact(
                layout.buildDirectory.file("xcframework-zips/BusyLibKMP-release.xcframework.zip")
            ) {
                builtBy(zipXCFrameworkRelease)
            }
        }
    }
}
