package sh.hnet.contacts.ui.editor

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract

/**
 * The contact's photo picked in the family's Gallery (the owner, 1 Dec 2026: its picker, not the system's sheet, so picking looks as in the rest of the family, as Messages' `PickInGallery`): `PICK` for one image, answered with its MediaStore address and a read grant in `data`. Without Gallery the system's photo picker stays ([offered]).
 */
class PickInGallery : ActivityResultContract<Unit, Uri?>() {
    override fun createIntent(context: Context, input: Unit): Intent = intent()

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.data?.takeIf { resultCode == Activity.RESULT_OK }

    companion object {
        private const val GALLERY = "sh.hnet.gallery"

        private fun intent() = Intent(Intent.ACTION_PICK).setPackage(GALLERY).setType("image/*")

        /** Whether Gallery is there to pick in (the manifest's `<queries>` lets the app see it). */
        fun offered(context: Context): Boolean = context.packageManager.resolveActivity(intent(), PackageManager.ResolveInfoFlags.of(0)) != null
    }
}
