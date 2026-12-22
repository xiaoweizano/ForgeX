package ${project.packageName}

/**
 * Greets a name; kept trivial on purpose so the generated test has something real to assert.
 */
fun greet(name: String?): String =
    if (name.isNullOrBlank()) {
        "Hello, stranger"
    } else {
        "Hello, " + name.trim()
    }

fun main(args: Array<String>) {
    val name = if (args.isNotEmpty()) args[0] else "world"
    println(greet(name))
}