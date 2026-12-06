package id.pkai.keyboard.data

import android.os.Handler
import android.os.Looper
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** Menjalankan pekerjaan di thread latar lalu mengirim hasil ke thread UI. */
object Bg {
    private val pool: ExecutorService = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    fun <T> run(work: () -> T, done: (T) -> Unit): Future<*> =
        pool.submit {
            val result = work()
            main.post { done(result) }
        }
}
