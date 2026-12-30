package app.gahomatherapy.agnihotramitra.activity

import android.media.MediaPlayer
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.gahomatherapy.agnihotramitra.R
import app.gahomatherapy.agnihotramitra.databinding.ActivityInformationBinding

class InformationActivity : AppCompatActivity() {

    private lateinit var binding: ActivityInformationBinding
    private var mediaPlayer: MediaPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityInformationBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, systemBars.top, 0, systemBars.bottom)
            insets
        }

        binding.listen2.setOnClickListener {
            playAudio(R.raw.set)
        }

        binding.Listen.setOnClickListener {
            playAudio(R.raw.rise)
        }
    }

    private fun playAudio(audioResId: Int) {
        // Release any existing MediaPlayer instance to avoid conflicts
        mediaPlayer?.release()

        // Create a new MediaPlayer instance
        mediaPlayer = MediaPlayer.create(applicationContext, audioResId)
        mediaPlayer?.apply {
            // Start playback
            start()

            // Disable both buttons during playback
            binding.Listen.isEnabled = false
            binding.listen2.isEnabled = false
            binding.Listen.background =
                applicationContext.getDrawable(R.drawable.disable_round_button)
            binding.listen2.background =
                applicationContext.getDrawable(R.drawable.disable_round_button)

            setOnCompletionListener {
                // Re-enable buttons after playback completes
                binding.Listen.isEnabled = true
                binding.listen2.isEnabled = true
                binding.Listen.background = applicationContext.getDrawable(R.drawable.round_button)
                binding.listen2.background = applicationContext.getDrawable(R.drawable.round_button)
                release() // Release MediaPlayer resources
                mediaPlayer = null // Avoid memory leaks
            }

            setOnErrorListener { _, _, _ ->
                // Re-enable buttons if an error occurs
                binding.Listen.isEnabled = true
                binding.listen2.isEnabled = true
                binding.Listen.background = applicationContext.getDrawable(R.drawable.round_button)
                binding.listen2.background = applicationContext.getDrawable(R.drawable.round_button)
                release() // Release MediaPlayer resources
                mediaPlayer = null // Avoid memory leaks
                true // Signal the error was handled
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // Ensure MediaPlayer is released when activity is destroyed
        mediaPlayer?.release()
        mediaPlayer = null
    }
}


