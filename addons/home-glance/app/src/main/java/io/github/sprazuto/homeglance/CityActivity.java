package io.github.sprazuto.homeglance;

import android.app.Activity;
import android.os.Bundle;
import android.widget.EditText;

/** The city and country fields; saving clears the geocoded position so the next fetch looks it up again. */
public final class CityActivity extends Activity {
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_city);
        Repository repo = new Repository(this);
        EditText city = findViewById(R.id.city);
        EditText country = findViewById(R.id.country);
        city.setText(repo.city());
        country.setText(repo.country());
        findViewById(R.id.save).setOnClickListener(v -> {
            String c = city.getText().toString().trim();
            String k = country.getText().toString().trim();
            if (!c.isEmpty() && !k.isEmpty()) {
                repo.setCity(c, k);
                Background.fetchNow(this);
                finish();
            }
        });
    }
}
