package com.mmo306.mybbtv.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.ByteArrayInputStream

/** 把内存里生成的 MPD 当作数据源提供给 ExoPlayer */
class ManifestDataSource(private val bytes: ByteArray) : DataSource {

    private var stream: ByteArrayInputStream? = null

    override fun addTransferListener(transferListener: TransferListener) {}

    override fun open(dataSpec: DataSpec): Long {
        stream = ByteArrayInputStream(bytes)
        return bytes.size.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val s = stream ?: return C.RESULT_END_OF_INPUT
        val n = s.read(buffer, offset, length)
        return if (n == -1) C.RESULT_END_OF_INPUT else n
    }

    override fun getUri(): Uri? = null

    override fun getResponseHeaders(): Map<String, List<String>> = emptyMap()

    override fun close() {
        stream?.close()
        stream = null
    }
}
