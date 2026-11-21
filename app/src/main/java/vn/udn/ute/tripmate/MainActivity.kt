package vn.udn.ute.tripmate

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import vn.udn.ute.tripmate.databinding.ActivityMainBinding
import vn.udn.ute.tripmate.ui.auth.WelcomeFragment

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(
                    R.id.main_fragment_container,
                    WelcomeFragment()
                )
                .commit()
        }
    }
}
