package vn.udn.ute.tripmate.data.remote.firestore

import android.net.Uri
import android.util.Base64
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import okio.Buffer
import vn.udn.ute.tripmate.utils.AvatarImage
import vn.udn.ute.tripmate.utils.Constants
import java.io.IOException

/**
 * Coil đọc ảnh đại diện "firestore:avatars/{uid}?v=.." từ tài liệu Firestore avatars/{uid} (base64 JPEG).
 * Đăng ký trong ImageLoader dùng chung nên mọi imageView.load(avatarUrl) hiện có đều dùng được, không sửa từng màn.
 */
class FirestoreAvatarFetcher(
    private val uid: String,
    private val options: Options,
    private val db: () -> FirebaseFirestore,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val snapshot = withTimeout(Constants.NETWORK_TIMEOUT_MS) { db().collection(COLLECTION).document(uid).get().await() }
        val data = snapshot.getString(FIELD_DATA) ?: throw IOException("Chưa có ảnh đại diện")
        val bytes = Base64.decode(data, Base64.DEFAULT)
        return SourceResult(
            source = ImageSource(Buffer().write(bytes), options.context),
            mimeType = "image/jpeg",
            dataSource = DataSource.NETWORK,
        )
    }

    class Factory(
        private val db: () -> FirebaseFirestore,
    ) : Fetcher.Factory<Uri> {
        override fun create(
            data: Uri,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher? = AvatarImage.uidOf(data.toString())?.let { FirestoreAvatarFetcher(it, options, db) }
    }

    companion object {
        const val COLLECTION = "avatars"
        const val FIELD_DATA = "data"
    }
}
