package tv.tutu.desktop

import uk.co.caprica.vlcj.factory.discovery.provider.DiscoveryDirectoryProvider
import java.io.File

/**
 * Tells VLC's Java bridge where the copy of VLC bundled with the Windows installer is (…\TuTu TV\app\resources\vlc),
 * ahead of any VLC installed on the PC. vlcj then sets up both libraries and the plugin folder itself.
 */
class BundledVlc : DiscoveryDirectoryProvider {
    override fun priority(): Int = 10
    override fun directories(): Array<String> = listOfNotNull(dir()?.absolutePath).toTypedArray()
    override fun supported(): Boolean = dir() != null

    companion object {
        fun dir(): File? = System.getProperty("compose.application.resources.dir")?.let { File(it, "vlc") }?.takeIf { it.isDirectory }
    }
}
