package com.mmo306.mybbtv.net

import okhttp3.Dns
import java.net.Inet4Address
import java.net.InetAddress

/** 网络公共工具：优先 IPv4（部分电视网络 IPv6 不通会导致连接超时/极慢） */
object Net {
    val ipv4Dns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            return try {
                val all = Dns.SYSTEM.lookup(hostname)
                val v4 = all.filterIsInstance<Inet4Address>()
                v4.ifEmpty { all }
            } catch (e: Exception) {
                emptyList()
            }
        }
    }
}
