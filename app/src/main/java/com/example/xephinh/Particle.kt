data class Particle(
    var x: Float,
    var y: Float,
    var dx: Float,
    var dy: Float,
    var alpha: Int,
    val color: Int,
    val size: Float,
    private val gravity: Float = 0.5f
) {
    fun update(): Boolean {
        x += dx
        y += dy
        dy += gravity
        alpha -= 5
        return true
    }

    fun isAlive(): Boolean = alpha > 0
}