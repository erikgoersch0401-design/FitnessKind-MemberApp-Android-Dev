package com.example.fitnesskindv6.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fitnesskindv6.ChatMessage
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AiViewModel(private val client: CrownbotClient) : ViewModel() {

    private val _uiState = MutableStateFlow<ChatUiState>(ChatUiState.Idle)
    val uiState = _uiState.asStateFlow()

    private val _messages = mutableListOf<ChatMessage>()
    
    private val _newMessagesEvent = MutableSharedFlow<ChatMessage>()
    val newMessagesEvent = _newMessagesEvent.asSharedFlow()

    fun sendMessage(userText: String) {
        val userMsg = ChatMessage(userText, true)
        _messages.add(userMsg)
        updateState()
        
        viewModelScope.launch {
            _newMessagesEvent.emit(userMsg)
            _uiState.value = ChatUiState.Loading
            
            val response = client.sendMessage(userText)
            
            val aiMsg = ChatMessage(response, false)
            _messages.add(aiMsg)
            _newMessagesEvent.emit(aiMsg)
            updateState()
        }
    }

    private fun updateState() {
        _uiState.value = ChatUiState.Success(_messages.toList())
    }
}