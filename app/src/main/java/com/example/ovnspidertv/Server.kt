package com.example.ovnspidertv

data class Server(
    val country: String,
    val ip: String,
    val score: Int,
    val ping: Int,
    val config: String,
    val measuredPingMs: Int = -1
)
