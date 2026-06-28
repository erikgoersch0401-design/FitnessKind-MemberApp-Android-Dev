package com.example.fitnesskindv6.ai

import com.example.fitnesskindv6.ChatMessage

sealed interface ChatUiState {
    object Idle : ChatUiState
    object Loading : ChatUiState
    data class Success(val messages: List<ChatMessage>) : ChatUiState
    data class Error(val message: String) : ChatUiState
}