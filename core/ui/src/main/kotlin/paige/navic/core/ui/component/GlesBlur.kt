/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.core.ui.component

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

private const val MAX_TAPS = 32

private const val VERTEX_SHADER = """
attribute vec2 aPos;
attribute vec2 aUv;
varying vec2 vUv;
void main() {
	gl_Position = vec4(aPos, 0.0, 1.0);
	vUv = vec2(aUv.x, 1.0 - aUv.y);
}
"""

private const val BLUR_SHADER = """
precision mediump float;
uniform sampler2D uTex;
uniform vec2 uStep;
uniform float uSigma;
varying vec2 vUv;
void main() {
	vec4 sum = vec4(0.0);
	float total = 0.0;
	for (int i = -$MAX_TAPS; i <= $MAX_TAPS; i++) {
		float o = float(i);
		float w = exp(-(o * o) / (2.0 * uSigma * uSigma));
		sum += texture2D(uTex, vUv + uStep * o) * w;
		total += w;
	}
	gl_FragColor = sum / total;
}
"""

internal object GlesBlur {
	private val lock = Any()

	private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
	private var context: EGLContext = EGL14.EGL_NO_CONTEXT
	private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
	private var owner: Thread? = null

	private var program = 0
	private var aPos = 0
	private var aUv = 0
	private var uTex = 0
	private var uStep = 0
	private var uSigma = 0

	private val textures = IntArray(2)
	private val framebuffers = IntArray(2)
	private var width = 0
	private var height = 0

	private val vertices: FloatBuffer = ByteBuffer
		.allocateDirect(16 * Float.SIZE_BYTES)
		.order(ByteOrder.nativeOrder())
		.asFloatBuffer()
		.apply {
			put(
				floatArrayOf(
					-1f, -1f, 0f, 0f,
					1f, -1f, 1f, 0f,
					-1f, 1f, 0f, 1f,
					1f, 1f, 1f, 1f
				)
			)
			position(0)
		}

	fun blur(input: Bitmap, radius: Float, scale: Float): Bitmap {
		synchronized(lock) {
			ensureContext()

			val factor = scale.coerceIn(0.05f, 1f)
			val w = (input.width * factor).toInt().coerceAtLeast(1)
			val h = (input.height * factor).toInt().coerceAtLeast(1)
			val source = if (w == input.width && h == input.height) input else input.scale(w, h)

			try {
				ensureTargets(w, h)

				GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[0])
				GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, source)

				val sigma = 0.4f * radius.coerceIn(1f, 25f) + 0.6f
				drawPass(textures[0], framebuffers[1], 1f / w, 0f, sigma)
				drawPass(textures[1], framebuffers[0], 0f, 1f / h, sigma)

				val pixels = readTarget(w, h)

				return createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
					setPixels(pixels, 0, w, 0, 0, w, h)
				}
			} finally {
				if (source !== input) source.recycle()
			}
		}
	}

	private var readBuffer: ByteBuffer? = null

	private fun readTarget(w: Int, h: Int): IntArray {
		val size = w * h
		val needed = size * 4
		val buffer = readBuffer?.takeIf { it.capacity() >= needed }
			?: ByteBuffer.allocateDirect(needed).order(ByteOrder.nativeOrder())
				.also { readBuffer = it }
		buffer.clear()

		GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffers[0])
		GLES20.glReadPixels(
			0, 0, w, h,
			GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer
		)

		return rgbaToArgb(buffer, size)
	}

	private fun drawPass(source: Int, target: Int, stepX: Float, stepY: Float, sigma: Float) {
		GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target)
		GLES20.glViewport(0, 0, width, height)
		GLES20.glClearColor(0f, 0f, 0f, 0f)
		GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
		GLES20.glUseProgram(program)
		GLES20.glDisable(GLES20.GL_BLEND)
		GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
		GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, source)
		GLES20.glUniform1i(uTex, 0)
		GLES20.glUniform2f(uStep, stepX, stepY)
		GLES20.glUniform1f(uSigma, sigma)

		vertices.position(0)
		GLES20.glEnableVertexAttribArray(aPos)
		GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, vertices)
		vertices.position(2)
		GLES20.glEnableVertexAttribArray(aUv)
		GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 16, vertices)

		GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

		GLES20.glDisableVertexAttribArray(aPos)
		GLES20.glDisableVertexAttribArray(aUv)
	}

	private fun ensureTargets(w: Int, h: Int) {
		if (w == width && h == height) return
		width = w
		height = h

		for (i in 0..1) {
			GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[i])
			GLES20.glTexImage2D(
				GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0,
				GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null
			)
			GLES20.glTexParameteri(
				GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR
			)
			GLES20.glTexParameteri(
				GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR
			)
			GLES20.glTexParameteri(
				GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE
			)
			GLES20.glTexParameteri(
				GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE
			)
			GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffers[i])
			GLES20.glFramebufferTexture2D(
				GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
				GLES20.GL_TEXTURE_2D, textures[i], 0
			)
			check(
				GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) ==
					GLES20.GL_FRAMEBUFFER_COMPLETE
			) { "incomplete framebuffer for ${w}x$h" }
		}

		GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
		GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
	}

	private var initialized = false

	private fun ensureContext() {
		if (!initialized) {
			display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
			check(display != EGL14.EGL_NO_DISPLAY) { "no egl display" }

			val version = IntArray(2)
			check(EGL14.eglInitialize(display, version, 0, version, 1)) { "egl init failed" }

			val configs = arrayOfNulls<EGLConfig>(1)
			val count = IntArray(1)
			check(
				EGL14.eglChooseConfig(
					display,
					intArrayOf(
						EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
						EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
						EGL14.EGL_RED_SIZE, 8,
						EGL14.EGL_GREEN_SIZE, 8,
						EGL14.EGL_BLUE_SIZE, 8,
						EGL14.EGL_ALPHA_SIZE, 8,
						EGL14.EGL_NONE
					),
					0, configs, 0, 1, count, 0
				) && count[0] > 0
			) { "no egl config" }

			val config = configs[0]!!
			context = EGL14.eglCreateContext(
				display, config, EGL14.EGL_NO_CONTEXT,
				intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
			)
			check(context != EGL14.EGL_NO_CONTEXT) { "no egl context" }

			surface = EGL14.eglCreatePbufferSurface(
				display, config,
				intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0
			)
			check(surface != EGL14.EGL_NO_SURFACE) { "no egl surface" }

			makeCurrent()

			GLES20.glGenTextures(2, textures, 0)
			GLES20.glGenFramebuffers(2, framebuffers, 0)
			program = buildProgram()
			aPos = GLES20.glGetAttribLocation(program, "aPos")
			aUv = GLES20.glGetAttribLocation(program, "aUv")
			uTex = GLES20.glGetUniformLocation(program, "uTex")
			uStep = GLES20.glGetUniformLocation(program, "uStep")
			uSigma = GLES20.glGetUniformLocation(program, "uSigma")
			initialized = true
		} else {
			makeCurrent()
		}
	}

	private fun makeCurrent() {
		val current = Thread.currentThread()
		if (owner !== current) {
			if (owner != null) {
				EGL14.eglMakeCurrent(
					display,
					EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT
				)
			}
			owner = current
		}
		check(
			EGL14.eglMakeCurrent(
				display,
				surface,
				surface,
				context
			)
		) { "egl make current failed" }
	}

	private fun buildProgram(): Int {
		val vertex = compile(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
		val fragment = compile(GLES20.GL_FRAGMENT_SHADER, BLUR_SHADER)
		val program = GLES20.glCreateProgram()
		GLES20.glAttachShader(program, vertex)
		GLES20.glAttachShader(program, fragment)
		GLES20.glLinkProgram(program)
		GLES20.glDeleteShader(vertex)
		GLES20.glDeleteShader(fragment)
		val status = IntArray(1)
		GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
		check(status[0] == GLES20.GL_TRUE) { "link: ${GLES20.glGetProgramInfoLog(program)}" }
		return program
	}

	private fun compile(type: Int, source: String): Int {
		val shader = GLES20.glCreateShader(type)
		GLES20.glShaderSource(shader, source)
		GLES20.glCompileShader(shader)
		val status = IntArray(1)
		GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
		check(status[0] == GLES20.GL_TRUE) { "compile: ${GLES20.glGetShaderInfoLog(shader)}" }
		return shader
	}
}

internal fun rgbaToArgb(buffer: ByteBuffer, size: Int): IntArray {
	val pixels = IntArray(size)
	for (i in 0 until size) {
		val o = i * 4
		pixels[i] = ((buffer.get(o + 3).toInt() and 0xff) shl 24) or
			((buffer.get(o).toInt() and 0xff) shl 16) or
			((buffer.get(o + 1).toInt() and 0xff) shl 8) or
			(buffer.get(o + 2).toInt() and 0xff)
	}
	return pixels
}
