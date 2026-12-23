package com.dandatools.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.dandatools.R
import com.dandatools.ui.AppState
import com.dandatools.ui.components.CardGroup
import com.dandatools.ui.components.ChildScreen
import com.dandatools.ui.components.FlatCard
import com.dandatools.ui.components.ItemPosition
import com.dandatools.ui.components.positionOf
import com.dandatools.ui.theme.Dimens

private class Credit(val name: String, val url: String?, val role: Int? = null)

private val CREDITS = listOf(
    listOf(Credit("Sanggi18", "github.com/Sanggi18", R.string.credit_developer)),
    listOf(
        Credit("Danda420/RomTools", "github.com/Danda420/RomTools", R.string.credit_logic),
        Credit("ryanistr/RomTools-GUI", "github.com/ryanistr/RomTools-GUI", R.string.credit_reference),
        Credit("DNA Android", "t.me/OrcaOnSteroids", R.string.credit_reference),
        Credit("Kaorios Toolbox", "github.com/K30pro123/Kaorios-Toolbox", R.string.credit_framework),
        Credit("MIO-KITCHEN", "github.com/ColdWindScholar/MIO-KITCHEN-SOURCE", R.string.credit_reference),
        Credit("UKA by kory-vadim", null, R.string.credit_reference)
    ),
    listOf(
        Credit("Android_boot_image_editor", "github.com/cfig/Android_boot_image_editor"),
        Credit("payload-dumper-rs", "github.com/cyberphantom52/payload-dumper-rs"),
        Credit("erofs-utils by sekaiacg", "github.com/sekaiacg/erofs-utils"),
        Credit("Payload_Repack_Tool", "github.com/snowwolf725/Payload_Repack_Tool"),
        Credit("sdat2img", "github.com/xpirt/sdat2img"),
        Credit("img2sdat", "github.com/xpirt/img2sdat"),
        Credit("imgextractor by althafvly", "github.com/althafvly/AmlogicKitchen"),
        Credit("PySIMG", "github.com/dlenski/PySIMG")
    ),
    listOf(
        Credit("Magisk, magiskboot", "github.com/topjohnwu/Magisk"),
        Credit("erofs-utils", "github.com/erofs/erofs-utils"),
        Credit("e2fsprogs", "github.com/tytso/e2fsprogs"),
        Credit("f2fs-tools", "github.com/jaegeuk/f2fs-tools"),
        Credit("AOSP lpmake, e2fsdroid, libsparse", "android.googlesource.com/platform/system/extras"),
        Credit("Brotli", "github.com/google/brotli"),
        Credit("Zstandard", "github.com/facebook/zstd"),
        Credit("zstd-jni", "github.com/luben/zstd-jni"),
        Credit("LZ4", "github.com/lz4/lz4"),
        Credit("XZ Utils", "github.com/tukaani-project/xz"),
        Credit("libdeflate", "github.com/ebiggers/libdeflate"),
        Credit("bzip2", "sourceware.org/bzip2")
    ),
    listOf(
        Credit("smali, baksmali, dexlib2", "github.com/google/smali"),
        Credit("sora-editor", "github.com/Rosemoe/sora-editor"),
        Credit("Material Icons", "github.com/google/material-design-icons")
    )
)

@Composable
fun CreditsScreen(state: AppState) {
    val context = LocalContext.current
    ChildScreen(title = stringResource(R.string.credit), onBack = state::back) {
        CREDITS.forEach { group ->
            CardGroup {
                group.forEachIndexed { index, item ->
                    CreditRow(positionOf(index, group.size), item) { openLink(context, it) }
                }
            }
        }
    }
}

@Composable
private fun CreditRow(position: ItemPosition, credit: Credit, onOpen: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val url = credit.url
    FlatCard(position = position, onClick = if (url == null) null else ({ onOpen(url) })) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = Dimens.row).padding(horizontal = Dimens.inner, vertical = Dimens.item),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(text = credit.name, style = MaterialTheme.typography.titleMedium)
                if (credit.role != null) Text(text = stringResource(credit.role), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                if (url != null) Text(text = url, style = MaterialTheme.typography.bodySmall, color = colors.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (url != null) {
                Spacer(Modifier.width(Dimens.item))
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(Dimens.mark))
            }
        }
    }
}

private fun openLink(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://$url")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }.onFailure { Toast.makeText(context, url, Toast.LENGTH_SHORT).show() }
}
