import com.isycat.cardstudio.gradle.CARD_STUDIO
import com.isycat.cardstudio.gradle.cardTargets

// A card plugin's :plugin module: its card editor, on the kit the card plugins share, for a program built on the editor
// module host. The program adds the plugin's editor module and its card file type; nothing here knows the program.
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("com.isycat.cardstudio.publish")
}

cardTargets()

kotlin {
    sourceSets {
        commonMain.dependencies {
            api("com.isycat.cardstudio:kit-editor:$CARD_STUDIO")
        }
        jvmTest.dependencies {
            implementation("com.isycat.cardstudio:kit-testing:$CARD_STUDIO")
        }
    }
}

tasks.named<Test>("jvmTest") {
    useJUnitPlatform()
    maxHeapSize = "2g"
}
