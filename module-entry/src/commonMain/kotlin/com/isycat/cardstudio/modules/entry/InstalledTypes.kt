package com.isycat.cardstudio.modules.entry

import androidx.compose.runtime.Composable
import com.isycat.editormodule.extension.EditorExtensionHost
import com.isycat.editormodule.extension.EditorPanel
import com.isycat.editormodule.extension.ExtensionCommand
import com.isycat.editormodule.extension.FileDocumentType
import com.isycat.editormodule.extension.ModuleContext
import com.isycat.editormodule.extension.PanelPlace
import toolkit.appshell.PreferencesPage
import toolkit.appshell.keys.KeyDeclaration
import kotlin.reflect.KClass

/** Collects the file types a module brings in [types]. What else a module can add to a program isn't carried over yet, and fails. */
internal class InstalledTypes(private val module: String, private val types: MutableMap<String, FileDocumentType>) : EditorExtensionHost {
    override fun files(type: FileDocumentType) {
        require(type.id !in types) { "two file types are called ${type.id}" }
        types[type.id] = type
    }

    private fun no(what: String): Nothing =
        throw UnsupportedOperationException("$module adds $what, which a module loaded at run time can't")

    override fun preferences(page: PreferencesPage) = no("a Preferences page")

    override fun panel(panel: EditorPanel<PanelPlace>) = no("the panel ${panel.id}")

    override fun layer(layer: @Composable (PanelPlace) -> Unit) = no("a layer over the window")

    override fun barItem(item: @Composable () -> Unit) = no("a sign in the window's bar")

    override fun command(command: ExtensionCommand) = no("a command")

    override fun keys(declared: List<KeyDeclaration>) = no("keys")

    override fun <T : Any> service(type: KClass<T>, make: (ModuleContext) -> T) = no("the service ${type.simpleName}")
}
