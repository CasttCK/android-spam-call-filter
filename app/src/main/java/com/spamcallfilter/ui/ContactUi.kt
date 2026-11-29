package com.spamcallfilter.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.spamcallfilter.data.ContactInfo
import com.spamcallfilter.data.ContactsChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Busca o contato da agenda em segundo plano (null enquanto carrega ou se não estiver na agenda). */
@Composable
fun rememberContact(number: String): State<ContactInfo?> {
    val context = LocalContext.current
    return produceState<ContactInfo?>(null, number) {
        value = withContext(Dispatchers.IO) { ContactsChecker.findContact(context, number) }
    }
}

/** Foto do contato em círculo; sem foto, mostra a inicial do nome (ou um ícone se desconhecido). */
@Composable
fun ContactAvatar(contact: ContactInfo?, size: Dp) {
    val context = LocalContext.current
    val photo by produceState<ImageBitmap?>(null, contact?.photoUri) {
        value = contact?.photoUri?.let { uri ->
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(Uri.parse(uri))?.use {
                        BitmapFactory.decodeStream(it)?.asImageBitmap()
                    }
                }.getOrNull()
            }
        }
    }
    val mod = Modifier.size(size).clip(CircleShape)
    val bitmap = photo
    if (bitmap != null) {
        Image(bitmap, contentDescription = contact?.name, modifier = mod, contentScale = ContentScale.Crop)
    } else {
        Box(mod.background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            val initial = contact?.name?.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()
            if (initial != null) {
                Text(
                    initial.toString(),
                    fontSize = (size.value * 0.42f).sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            } else {
                Icon(Icons.Filled.Person, null, Modifier.size(size * 0.55f), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}
