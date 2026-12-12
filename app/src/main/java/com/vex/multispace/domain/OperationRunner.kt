package com.vex.multispace.domain

import com.vex.multispace.domain.model.DomainError
import com.vex.multispace.domain.model.DomainException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One operation's place: the last state it published, whether it has ended, and why if the phone
 * threw instead of answering.
 */
data class OperationRecord<out T>(
  val state: T,
  val finished: Boolean,
  val error: DomainError? = null,
)

/**
 * Runs the operations that outlive the screen that started them: creating a user, cloning an app,
 * waiting for the store to install one. [scope] belongs to the process, so a screen that goes away
 * does not cancel the work, and the next screen reads the same record instead of showing nothing.
 *
 * A process kill still ends the operation: this keeps the record while the app is alive, and
 * [onFinished] writes the end of each operation to the diagnostics log so the outcome is not lost
 * with the process.
 */
class OperationRunner<T>(
  private val scope: CoroutineScope,
  private val onFinished: (key: String, record: OperationRecord<T>) -> Unit = { _, _ -> },
) {
  private val _records = MutableStateFlow<Map<String, OperationRecord<T>>>(emptyMap())
  val records: StateFlow<Map<String, OperationRecord<T>>> = _records.asStateFlow()

  private val jobs = mutableMapOf<String, Job>()

  fun record(key: String): OperationRecord<T>? = _records.value[key]

  fun isRunning(key: String): Boolean = record(key)?.finished == false

  /**
   * Starts [block] under [key], or does nothing when one is already running there. [initial] is
   * shown until the block publishes its own state; the block's return value is the end state.
   */
  fun start(
    key: String,
    initial: T,
    block: suspend (publish: (T) -> Unit) -> T,
  ): Boolean =
    synchronized(jobs) {
      if (jobs[key]?.isActive == true) return false
      publish(key, OperationRecord(initial, finished = false))
      jobs[key] =
        scope.launch {
          try {
            val end = block { progress -> publish(key, OperationRecord(progress, finished = false)) }
            finish(key, OperationRecord(end, finished = true))
          } catch (cancelled: CancellationException) {
            // The process is going away, so there is no screen left to report to either.
            _records.update { it - key }
            throw cancelled
          } catch (failure: Throwable) {
            val error = (failure as? DomainException)?.error ?: DomainError.Unexpected(key)
            val last = record(key)?.state ?: initial
            finish(key, OperationRecord(last, finished = true, error = error))
          } finally {
            synchronized(jobs) { jobs.remove(key) }
          }
        }
      true
    }

  /** Drops a finished record once a screen has shown it. */
  fun forget(key: String) {
    _records.update { it - key }
  }

  private fun publish(
    key: String,
    record: OperationRecord<T>,
  ) {
    _records.update { it + (key to record) }
  }

  private fun finish(
    key: String,
    record: OperationRecord<T>,
  ) {
    publish(key, record)
    onFinished(key, record)
  }
}
