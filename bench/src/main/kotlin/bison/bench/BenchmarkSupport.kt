package bison.bench

internal object BenchmarkSupport {
    private val environmentIterations = System.getenv("ITERATIONS") ?: "100000"
    private val environmentWarmup = System.getenv("WARMUP")
    val execution = System.getenv("BISON_EXECUTION") ?: "native"

    fun iterations(): Int = positiveEnv(environmentIterations, "ITERATIONS")

    fun warmup(): Int = environmentWarmup?.let { nonNegativeEnv(it, "WARMUP") } ?: 20_000

    private fun positiveEnv(value: String, name: String): Int {
        val parsed = nonNegativeEnv(value, name)
        require(parsed > 0) { "$name must be greater than zero" }
        return parsed
    }

    private fun nonNegativeEnv(value: String, name: String): Int {
        val parsed = value.toIntOrNull() ?: throw IllegalArgumentException("$name must be an integer")
        require(parsed >= 0) { "$name must not be negative" }
        return parsed
    }

    fun runRecord(role: String, iterations: Int, warmup: Int) {
        val runtime = jsonString("JVM ${System.getProperty("java.version")}")
        println(
            "{\"type\":\"run\",\"system\":\"bison\",\"phase\":\"SSO\"," +
                "\"role\":${jsonString(role)},\"iterations\":$iterations,\"warmup\":$warmup," +
                "\"execution\":${jsonString(execution)},\"runtime\":$runtime}"
        )
    }

    fun sample(iteration: Int, role: String, duration: Long) {
        println(
            "{\"type\":\"sample\",\"system\":\"bison\",\"phase\":\"SSO\"," +
                "\"iteration\":$iteration,\"role\":${jsonString(role)},\"duration_ns\":$duration}"
        )
    }

    private fun jsonString(value: String): String = buildString {
        append('"')
        value.forEach { character ->
            when (character) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (character < ' ') {
                    append("\\u")
                    append(character.code.toString(16).padStart(4, '0'))
                } else {
                    append(character)
                }
            }
        }
        append('"')
    }

    @Volatile
    var sink: Long = 0

    fun reportSink() {
        System.err.println("JVM correctness sink: $sink")
    }
}
