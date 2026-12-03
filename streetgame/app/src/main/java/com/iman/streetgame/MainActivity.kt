package com.iman.streetgame
import android.app.Activity
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import android.opengl.Matrix
import kotlin.math.*

class MainActivity : Activity() {
    private lateinit var game: GameView
    private lateinit var hud: TextView
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN)
        game = GameView(this)
        val root = FrameLayout(this)
        root.addView(game)
        hud = TextView(this).apply {
            text = "شهر بی‌قانون  •  پول: ۰  •  بسته‌ها: ۰/۵"
            setTextColor(Color.WHITE); textSize = 15f; typeface = Typeface.DEFAULT_BOLD
            setPadding(22, 14, 22, 14); setBackgroundColor(0xCC101B2B.toInt())
        }
        root.addView(hud, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        val signature = TextView(this).apply {
            text = "طراحی و توسعه: ایمان سعیدی"
            setTextColor(0xFFE9E6D8.toInt()); textSize = 11f
            setPadding(12, 7, 12, 7); setBackgroundColor(0x88101B2B.toInt())
        }
        root.addView(signature, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.LEFT))
        val controls = TextView(this).apply {
            text = "سمت چپ: حرکت  |  سمت راست: چرخش دوربین  |  پایین راست: دویدن"
            setTextColor(Color.WHITE); textSize = 11f; setPadding(14, 9, 14, 9)
            setBackgroundColor(0x99101B2B.toInt())
        }
        root.addView(controls, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        val stick = JoystickView(this) { x, y -> game.renderer.setMove(x, y) }
        root.addView(stick, FrameLayout.LayoutParams(170, 170, Gravity.BOTTOM or Gravity.LEFT).apply { leftMargin = 24; bottomMargin = 28 })
        val run = TextView(this).apply {
            text = "دویدن"; gravity = Gravity.CENTER; textSize = 14f; setTextColor(Color.WHITE)
            setPadding(22, 16, 22, 16); setBackgroundColor(0xDDB87927.toInt())
            setOnTouchListener { _, e -> game.renderer.setRun(e.action != MotionEvent.ACTION_UP && e.action != MotionEvent.ACTION_CANCEL); true }
        }
        root.addView(run, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.RIGHT).apply { rightMargin = 24; bottomMargin = 30 })
        val carButton = TextView(this).apply {
            text = "سوار ماشین"; gravity = Gravity.CENTER; textSize = 13f; setTextColor(Color.WHITE)
            setPadding(18, 13, 18, 13); setBackgroundColor(0xDD236B62.toInt())
            setOnClickListener { game.renderer.toggleDrive(); text = if (game.renderer.isDriving()) "پیاده شو" else "سوار ماشین" }
        }
        root.addView(carButton, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.RIGHT).apply { rightMargin = 24; bottomMargin = 94 })
        setContentView(root)
        game.onStats = { coins, done -> runOnUiThread { hud.text = "شهر بی‌قانون  •  پول: $coins  •  بسته‌ها: $done/5" + if (done >= 3) "  •  تحت تعقیب!" else "" } }
    }
    override fun onPause() { super.onPause(); game.onPause() }
    override fun onResume() { super.onResume(); game.onResume() }
}

private class GameView(activity: Activity) : GLSurfaceView(activity) {
    val renderer: CityRenderer
    var onStats: ((Int, Int) -> Unit)? = null
    private var lastX = 0f
    init {
        setEGLContextClientVersion(2)
        renderer = CityRenderer { c, d -> onStats?.invoke(c, d) }
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x / width.coerceAtLeast(1)
        val y = e.y / height.coerceAtLeast(1)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = x
                if (x < .52f) renderer.setMove(((x - .26f) * 3.8f).coerceIn(-1f,1f), ((.78f-y)*3.2f).coerceIn(-1f,1f))
                else renderer.setLook(0f, x > .78f && y > .68f)
            }
            MotionEvent.ACTION_MOVE -> {
                if (x < .52f) renderer.setMove(((x - .26f) * 3.8f).coerceIn(-1f,1f), ((.78f-y)*3.2f).coerceIn(-1f,1f))
                else {
                    renderer.setLook((x-lastX)*230f, x > .78f && y > .68f)
                    lastX = x
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                renderer.setMove(0f,0f); renderer.setLook(0f,false)
            }
        }
        return true
    }
}

private class CityRenderer(val stats: (Int, Int) -> Unit) : GLSurfaceView.Renderer {
    private lateinit var cube: Cube
    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val model = FloatArray(16)
    private val vp = FloatArray(16)
    private val mvp = FloatArray(16)
    @Volatile private var ix = 0f
    @Volatile private var iz = 0f
    @Volatile private var lookDelta = 0f
    @Volatile private var running = false
    fun setRun(value: Boolean) { running = value }
    private var px = 0f; private var pz = 0f; private var yaw = 0f
    @Volatile private var driving = false
    private var carX = 2.5f; private var carZ = 2.5f
    private var policeX = -16f; private var policeZ = -16f
    private var coins = 0; private var collected = 0
    private val parcels = arrayOf(floatArrayOf(5f,-4f), floatArrayOf(-7f,-8f), floatArrayOf(10f,8f), floatArrayOf(-11f,5f), floatArrayOf(1f,14f))
    private var lastStat = 0L
    fun setMove(x: Float, z: Float) { ix=x; iz=z }
    fun setLook(delta: Float, run: Boolean) { lookDelta=delta }
    fun toggleDrive() { if (driving) driving=false else if (hypot(px-carX,pz-carZ)<4.5f) driving=true }
    fun isDriving() = driving
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(.47f,.68f,.78f,1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        cube = Cube()
    }
    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        GLES20.glViewport(0,0,w,h)
        Matrix.perspectiveM(projection,0,58f,w.toFloat()/h.coerceAtLeast(1),.1f,140f)
    }
    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        yaw = (yaw + lookDelta).let { ((it % 360f)+360f)%360f }
        lookDelta = 0f
        val speed = if (driving) .30f else if (running) .19f else .105f
        val a = Math.toRadians(yaw.toDouble())
        val forwardX = sin(a).toFloat(); val forwardZ = -cos(a).toFloat()
        val rightX = cos(a).toFloat(); val rightZ = sin(a).toFloat()
        val dx = (rightX*ix + forwardX*iz)*speed
        val dz = (rightZ*ix + forwardZ*iz)*speed
        px = (px+dx).coerceIn(-24f,24f); pz=(pz+dz).coerceIn(-24f,24f)
        if (driving) { carX=px; carZ=pz }
        if (collected >= 3) {
            val pdx=px-policeX; val pdz=pz-policeZ; val distance=hypot(pdx,pdz).coerceAtLeast(.001f)
            policeX += pdx/distance*.035f; policeZ += pdz/distance*.035f
        }
        for (i in parcels.indices) if (i >= collected && hypot(px-parcels[i][0],pz-parcels[i][1]) < 1.35f) {
            collected++; coins+=250; stats(coins,collected)
        }
        val camX = px - forwardX*7.5f
        val camZ = pz - forwardZ*7.5f
        Matrix.setLookAtM(view,0,camX,6.1f,camZ,px,1.1f,pz,0f,1f,0f)
        Matrix.multiplyMM(vp,0,projection,0,view,0)
        drawBox(0f,-.35f,0f,56f,.5f,56f,.28f,.48f,.31f)
        drawBox(0f,-.06f,0f,6f,.12f,56f,.15f,.16f,.19f)
        drawBox(0f,-.055f,0f,56f,.11f,6f,.15f,.16f,.19f)
        for (i in -5..5) {
            drawBox(i*5f,.015f,0f,.055f,.025f,56f,.93f,.77f,.35f)
            drawBox(0f,.015f,i*5f,56f,.025f,.055f,.93f,.77f,.35f)
        }
        val colors = arrayOf(floatArrayOf(.62f,.35f,.27f),floatArrayOf(.32f,.43f,.58f),floatArrayOf(.68f,.58f,.39f),floatArrayOf(.34f,.53f,.47f),floatArrayOf(.48f,.43f,.57f))
        for (gx in -4..4) for (gz in -4..4) {
            if (abs(gx)<=1 || abs(gz)<=1) continue
            val x=gx*5.4f; val z=gz*5.4f
            val height=2.7f+((abs(gx*7+gz*3))%5)*.8f
            val c=colors[(abs(gx*7+gz*3))%colors.size]
            drawBox(x,height/2f,z,3.8f,height,3.8f,c[0],c[1],c[2])
            drawBox(x,height+.08f,z,3.95f,.16f,3.95f,.22f,.24f,.28f)
            for (floor in 0 until height.toInt()) for (side in -1..1 step 2) {
                drawBox(x+side*1.93f,floor+.8f,z,.035f,.38f,.55f,.77f,.84f,.88f)
                drawBox(x,floor+.8f,z+side*1.93f,.55f,.38f,.035f,.77f,.84f,.88f)
            }
        }
        for (i in -4..4 step 2) {
            drawBox(i*5.4f,1.5f,3.9f,.09f,3f,.09f,.12f,.13f,.15f)
            drawBox(i*5.4f,3.05f,3.9f,.55f,.12f,.55f,1f,.86f,.49f)
        }
        drawBox(carX,.38f,carZ,1.65f,.55f,2.65f,.10f,.34f,.48f)
        drawBox(carX,.78f,carZ-.12f,1.18f,.48f,1.25f,.20f,.54f,.66f)
        for (side in -1..1 step 2) for (front in -1..1 step 2)
            drawBox(carX+side*.78f,.22f,carZ+front*.82f,.24f,.42f,.42f,.06f,.07f,.08f)
        if (collected >= 3) {
            drawBox(policeX,.45f,policeZ,1.65f,.7f,2.7f,.08f,.12f,.20f)
            drawBox(policeX,.86f,policeZ,1.12f,.4f,1.2f,.16f,.20f,.28f)
            drawBox(policeX,.1f,policeZ,.48f,.12f,.22f,.92f,.12f,.12f)
        }
        for (i in collected until parcels.size) {
            val p=parcels[i]
            drawBox(p[0],.48f,p[1],.72f,.72f,.72f,.95f,.69f,.18f)
            drawBox(p[0],.87f,p[1],.76f,.07f,.76f,.98f,.88f,.51f)
        }
        if (!driving) {
            drawBox(px,.04f,pz,.9f,.07f,.65f,.12f,.14f,.15f)
            drawBox(px,.92f,pz,.62f,1.05f,.38f,.13f,.28f,.72f)
            drawBox(px,1.72f,pz,.48f,.48f,.48f,.79f,.58f,.43f)
            drawBox(px-.19f,.32f,pz,.18f,.62f,.2f,.12f,.13f,.17f)
            drawBox(px+.19f,.32f,pz,.18f,.62f,.2f,.12f,.13f,.17f)
            drawBox(px-.42f,1.02f,pz,.18f,.72f,.2f,.79f,.58f,.43f)
            drawBox(px+.42f,1.02f,pz,.18f,.72f,.2f,.79f,.58f,.43f)
        }
        val now=System.currentTimeMillis()
        if(now-lastStat>1000L){ stats(coins,collected); lastStat=now }
    }
    private fun drawBox(x:Float,y:Float,z:Float,sx:Float,sy:Float,sz:Float,r:Float,g:Float,b:Float) {
        Matrix.setIdentityM(model,0)
        Matrix.translateM(model,0,x,y,z)
        Matrix.scaleM(model,0,sx,sy,sz)
        Matrix.multiplyMM(mvp,0,vp,0,model,0)
        cube.draw(mvp,r,g,b)
    }
}

private class Cube {
    private val vertices = floatArrayOf(
        -.5f,-.5f,-.5f, .5f,-.5f,-.5f, .5f,.5f,-.5f, -.5f,.5f,-.5f,
        -.5f,-.5f,.5f, .5f,-.5f,.5f, .5f,.5f,.5f, -.5f,.5f,.5f
    )
    private val indices = shortArrayOf(0,1,2,0,2,3, 4,6,5,4,7,6, 0,4,5,0,5,1, 3,2,6,3,6,7, 1,5,6,1,6,2, 0,3,7,0,7,4)
    private val vb: FloatBuffer = ByteBuffer.allocateDirect(vertices.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(vertices); position(0) }
    private val ib: ShortBuffer = ByteBuffer.allocateDirect(indices.size*2).order(ByteOrder.nativeOrder()).asShortBuffer().apply { put(indices); position(0) }
    private val program: Int
    private val pos: Int
    private val matrix: Int
    private val color: Int
    init {
        val vs = "uniform mat4 uMVP; attribute vec4 aPosition; void main(){ gl_Position=uMVP*aPosition; }"
        val fs = "precision mediump float; uniform vec4 uColor; void main(){ gl_FragColor=uColor; }"
        val v=shader(GLES20.GL_VERTEX_SHADER,vs); val f=shader(GLES20.GL_FRAGMENT_SHADER,fs)
        program=GLES20.glCreateProgram(); GLES20.glAttachShader(program,v); GLES20.glAttachShader(program,f); GLES20.glLinkProgram(program)
        pos=GLES20.glGetAttribLocation(program,"aPosition"); matrix=GLES20.glGetUniformLocation(program,"uMVP"); color=GLES20.glGetUniformLocation(program,"uColor")
    }
    private fun shader(type:Int,src:String):Int {
        val s=GLES20.glCreateShader(type); GLES20.glShaderSource(s,src); GLES20.glCompileShader(s); return s
    }
    fun draw(mvp:FloatArray,r:Float,g:Float,b:Float) {
        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(matrix,1,false,mvp,0)
        GLES20.glUniform4f(color,r,g,b,1f)
        GLES20.glEnableVertexAttribArray(pos)
        GLES20.glVertexAttribPointer(pos,3,GLES20.GL_FLOAT,false,12,vb)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES,indices.size,GLES20.GL_UNSIGNED_SHORT,ib)
        GLES20.glDisableVertexAttribArray(pos)
    }
}
private class JoystickView(context: android.content.Context, val changed: (Float, Float) -> Unit) : android.view.View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var dx = 0f
    private var dy = 0f
    private var active = false
    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = min(width, height) * .43f
        paint.color = 0x66334455; canvas.drawCircle(cx, cy, r, paint)
        paint.color = 0xAAE9EDF2.toInt(); paint.style = Paint.Style.STROKE; paint.strokeWidth = 4f
        canvas.drawCircle(cx, cy, r, paint); paint.style = Paint.Style.FILL
        paint.color = if (active) 0xFFE0A64A.toInt() else 0xCCFFFFFF.toInt()
        canvas.drawCircle(cx + dx * r * .62f, cy + dy * r * .62f, r * .34f, paint)
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val cx = width / 2f; val cy = height / 2f; val r = min(width, height) * .43f
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                active = true; val x = e.x - cx; val y = e.y - cy; val len = hypot(x, y)
                val k = if (len > r) r / len else 1f
                dx = (x * k / r).coerceIn(-1f, 1f); dy = (y * k / r).coerceIn(-1f, 1f)
                changed(dx, -dy); invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { active = false; dx = 0f; dy = 0f; changed(0f, 0f); invalidate() }
        }
        return true
    }
}
