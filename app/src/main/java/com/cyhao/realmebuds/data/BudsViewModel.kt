package com.cyhao.realmebuds.data

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * 单 Activity 架构下的唯一 ViewModel：把 [BudsRepository] 的状态映射为 UI 状态，并转达用户操作。
 * 演示模式切换时会重建仓库实现。
 */
class BudsViewModel(context: Context) : ViewModel() {

    private val appContext = context.applicationContext
    private val settings = AppSettings(appContext)

    private var repository: BudsRepository =
        BudsRepositoryProvider.create(appContext, settings.demoMode)

    private val _state = MutableStateFlow(repository.state.value)
    val state: StateFlow<BudsState> = _state

    private val _scanning = MutableStateFlow(repository.scanning.value)
    val scanning: StateFlow<Boolean> = _scanning

    private val _scanResults = MutableStateFlow(repository.scanResults.value)
    val scanResults: StateFlow<List<ScannedDevice>> = _scanResults

    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val messages: SharedFlow<Int> = _messages

    private val _demoMode = MutableStateFlow(settings.demoMode)
    val demoMode: StateFlow<Boolean> = _demoMode

    private val updateRepository = UpdateRepository(appContext)
    private val _updateState = MutableStateFlow(UpdateUiState())
    val updateState: StateFlow<UpdateUiState> = _updateState
    private var updateCheckJob: Job? = null

    private val bindings = mutableListOf<Job>()

    init {
        bind(repository)
        updateRepository.cachedInfo()?.let { cached ->
            _updateState.value = UpdateUiState(info = cached)
        }
        // 启动时异步检查；24h 内命中缓存，无缓存/过期才联网。此时已通过首启同意门。
        refreshUpdate(force = false)
    }

    private fun bind(repo: BudsRepository) {
        bindings.forEach { it.cancel() }
        bindings.clear()
        bindings += viewModelScope.launch { repo.state.collect { _state.value = it } }
        bindings += viewModelScope.launch { repo.scanning.collect { _scanning.value = it } }
        bindings += viewModelScope.launch { repo.scanResults.collect { _scanResults.value = it } }
        bindings += viewModelScope.launch { repo.messages.collect { _messages.emit(it) } }
    }

    fun startScan() = repository.startScan()
    fun stopScan() = repository.stopScan()
    fun connect(device: ScannedDevice) = repository.connect(device)
    fun disconnect() = repository.disconnect()
    fun setAncMode(mode: AncMode) = repository.setAncMode(mode)
    fun setAncLevel(level: AncLevel) = repository.setAncLevel(level)
    fun setEq(preset: EqPreset) = repository.setEq(preset)
    fun setGesture(side: EarSide, type: GestureType, action: GestureAction) = repository.setGesture(side, type, action)
    fun setGameMode(enabled: Boolean) = repository.setGameMode(enabled)
    fun setDualConnection(enabled: Boolean) = repository.setDualConnection(enabled)
    fun setInEarDetection(enabled: Boolean) = repository.setInEarDetection(enabled)
    fun findBuds() = repository.findBuds()
    fun stopFindBuds() = repository.stopFindBuds()
    fun factoryReset() = repository.factoryReset()

    /**
     * 检查 GitHub Releases 更新。
     * @param force true 时忽略 24h 缓存强制联网（进入更新页/点击重试）。
     */
    fun refreshUpdate(force: Boolean) {
        val cached = updateRepository.cachedInfo()
        if (!force && cached != null && updateRepository.isCacheFresh(cached)) {
            _updateState.value = UpdateUiState(info = cached)
            return
        }
        if (updateCheckJob?.isActive == true) return
        val previous = _updateState.value.info ?: cached
        updateCheckJob = viewModelScope.launch {
            _updateState.value = UpdateUiState(loading = true, info = previous, error = false)
            updateRepository.fetchLatest()
                .onSuccess { info ->
                    updateRepository.save(info)
                    _updateState.value = UpdateUiState(info = info)
                }
                .onFailure {
                    _updateState.value = UpdateUiState(info = previous, error = true)
                }
        }
    }

    /** 切换演示模式：保存设置并重建仓库。 */
    fun setDemoMode(enabled: Boolean) {
        if (settings.demoMode == enabled) return
        val old = repository
        settings.demoMode = enabled
        _demoMode.value = enabled
        repository = BudsRepositoryProvider.create(appContext, enabled)
        old.close()
        bind(repository)
    }

    override fun onCleared() {
        repository.close()
        super.onCleared()
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return viewModelFactory {
                initializer { BudsViewModel(appContext) }
            }
        }
    }
}
