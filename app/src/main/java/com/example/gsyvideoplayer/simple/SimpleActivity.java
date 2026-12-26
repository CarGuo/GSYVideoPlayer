package com.example.gsyvideoplayer.simple;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import android.view.View;

import com.example.gsyvideoplayer.R;
import com.example.gsyvideoplayer.databinding.ActivitySimpleBinding;


public class SimpleActivity extends AppCompatActivity implements View.OnClickListener {

    ActivitySimpleBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);


        binding = ActivitySimpleBinding.inflate(getLayoutInflater());

        View rootView = binding.getRoot();
        setContentView(rootView);


        binding.simpleDetail1.setOnClickListener(this);
        binding.simpleDetail2.setOnClickListener(this);
        binding.simpleList1.setOnClickListener(this);
        binding.simpleList2.setOnClickListener(this);
        binding.simplePlayer.setOnClickListener(this);
    }


    @Override
    public void onClick(View view) {
        // Post-15.0.0: AGP optimized resource shrinking uses non-final resource IDs.
        final int clickedId = view.getId();
        if (clickedId == R.id.simple_player) {
            startActivity(new Intent(this, SimplePlayer.class));
        } else if (clickedId == R.id.simple_list_1) {
            startActivity(new Intent(this, SimpleListVideoActivityMode1.class));
        } else if (clickedId == R.id.simple_list_2) {
            startActivity(new Intent(this, SimpleListVideoActivityMode2.class));
        } else if (clickedId == R.id.simple_detail_1) {
            startActivity(new Intent(this, SimpleDetailActivityMode1.class));
        } else if (clickedId == R.id.simple_detail_2) {
            startActivity(new Intent(this, SimpleDetailActivityMode2.class));
        }
    }
}
