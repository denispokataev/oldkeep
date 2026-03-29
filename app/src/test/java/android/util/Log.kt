package android.util

/**
 * Stub implementation of android.util.Log for JVM unit tests.
 * In production, the real Android Log class is used.
 * All methods return int to match Android Log API.
 */
object Log {
    private const val MAX_TAG_LENGTH = 23

    private fun truncateTag(tag: String): String {
        return if (tag.length > MAX_TAG_LENGTH) tag.substring(0, MAX_TAG_LENGTH) else tag
    }

    @JvmStatic
    fun d(tag: String, msg: String): Int {
        println("D/${truncateTag(tag)}: $msg")
        return 1 // pretend we wrote 1 byte
    }

    @JvmStatic
    fun d(tag: String, msg: String, throwable: Throwable?): Int {
        println("D/${truncateTag(tag)}: $msg")
        throwable?.printStackTrace()
        return 1
    }

    @JvmStatic
    fun w(tag: String, msg: String): Int {
        println("W/${truncateTag(tag)}: $msg")
        return 1
    }

    @JvmStatic
    fun w(tag: String, msg: String, throwable: Throwable?): Int {
        println("W/${truncateTag(tag)}: $msg")
        throwable?.printStackTrace()
        return 1
    }

    @JvmStatic
    fun e(tag: String, msg: String): Int {
        println("E/${truncateTag(tag)}: $msg")
        return 1
    }

    @JvmStatic
    fun e(tag: String, msg: String, throwable: Throwable?): Int {
        println("E/${truncateTag(tag)}: $msg")
        throwable?.printStackTrace()
        return 1
    }

    @JvmStatic
    fun i(tag: String, msg: String): Int {
        println("I/${truncateTag(tag)}: $msg")
        return 1
    }

    @JvmStatic
    fun v(tag: String, msg: String): Int {
        println("V/${truncateTag(tag)}: $msg")
        return 1
    }
}
