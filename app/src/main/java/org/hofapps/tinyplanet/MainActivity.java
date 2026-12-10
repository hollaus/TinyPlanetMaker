package org.hofapps.tinyplanet;

import android.Manifest;
import android.app.AlertDialog;
import android.app.FragmentManager;
import android.app.ProgressDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.AssetFileDescriptor;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.RectF;
import android.media.MediaScannerConnection;
import android.media.MediaScannerConnection.MediaScannerConnectionClient;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.support.annotation.NonNull;
import android.support.design.widget.NavigationView;
import android.support.design.widget.Snackbar;
import android.support.v4.app.ActivityCompat;
import android.support.v4.view.GravityCompat;
import android.support.v4.widget.DrawerLayout;
import android.support.v7.app.ActionBarDrawerToggle;
import android.support.v7.app.AppCompatActivity;
import android.support.v7.widget.Toolbar;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ImageView;

import com.isseiaoki.simplecropview.CropImageView;

import org.opencv.android.OpenCVLoader;
import org.opencv.android.Utils;
import org.opencv.core.Mat;
import org.opencv.core.MatOfByte;
import org.opencv.core.MatOfInt;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

//import org.opencv.highgui.Highgui;

public class MainActivity extends AppCompatActivity implements PlanetMaker.PlanetChangeCallBack,
        MediaScannerConnectionClient,
        ActivityCompat.OnRequestPermissionsResultCallback, SamplesFragment.SampleSelectedCallBack {

    private NativeWrapper mNativeWrapper;
    private ImageView mImageView;
    private PlanetMaker mPlanetMaker;
    private int[] mSizeMinMax;

    private DrawerLayout mDrawerLayout;
    private ActionBarDrawerToggle mDrawerToggle;
    private GesturesDialogFragment gestureFragment;
    private SamplesFragment samplesFragment;
    private TabFragment tabFragment;
    private NavigationView mDrawer;
    private int mMenuItem = -1;
    private OnPlanetTouchListener mOnPlanetTouchListener;
    private MediaScannerConnection mMediaScannerConnection;
    private PlanetMaker.PlanetTaskCallBack mPlanetTaskCallBack;

    private static final int REQUEST_PERMISSION_WRITE_EXTERNAL_STORAGE= 2;
    private static final int REQUEST_PERMISSION_READ_EXTERNAL_STORAGE= 1;
    private static final int PICK_IMAGE_REQUEST = 1;
    public static final int MAX_IMG_SIZE = 4000;
    public static final int PREVIEW_IMG_SIZE = 800;
    private static final int MENU_ITEM_GALLERY = 0;
    private static final int MENU_ITEM_SHARE = 1;
    private static final String CLASS_NAME = "MainActivity";
    private static final String PANO_PREFIX = "PANO_";


    static {

        if (!OpenCVLoader.initLocal()) {
            Log.d(CLASS_NAME, "not inited");
        } else {
            System.loadLibrary("wrapper");
            Log.d(CLASS_NAME, "inited");
        }

    }


    @Override
    protected void onCreate(Bundle savedInstanceState) {

        Log.d(CLASS_NAME, "onCreate");
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_main);
        mImageView = findViewById(R.id.imageView);

        mOnPlanetTouchListener = new OnPlanetTouchListener(this);

        mImageView.setOnTouchListener(mOnPlanetTouchListener);

        initDrawer();

        initToolbar();

        mNativeWrapper = new NativeWrapper();

        mSizeMinMax = getResources().getIntArray(R.array.size_seekbar_values);

        mPlanetMaker = new PlanetMaker(mNativeWrapper, PREVIEW_IMG_SIZE, mSizeMinMax);

        mPlanetTaskCallBack = new PlanetMaker.PlanetTaskCallBack() {
            @Override
            public void onPlanetComputed(Mat mat) {
                updateImageView(mat);
            }
        };

        mPlanetMaker.setTaskCallBack(mPlanetTaskCallBack);

        initTabFragment();

        Intent intent = getIntent();

        // Did the user intended to open an image?
        if (Intent.ACTION_SEND.equals(intent.getAction()) && intent.getType() != null) {

            Uri imageUri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (imageUri != null) {
                FileLoader fileLoader = new FileLoader(this, isPano(imageUri));
                fileLoader.execute(imageUri);
            }


        } else {
            SharedPreferences pref = getSharedPreferences("org.hofapps.tinyplanet", Context.MODE_PRIVATE);

            if (pref.getBoolean("firstRun", true))
                showFirstTimeDialog();

            pref.edit().putBoolean("firstRun", false).commit();
        }

    }

    private void initTabFragment() {

        FragmentManager fragmentManager = getFragmentManager();

        tabFragment = (TabFragment) fragmentManager.findFragmentById(R.id.settings_fragment);

        tabFragment.initSeekBarValues((int) mPlanetMaker.getSize(), (int) mPlanetMaker.getScale(), (int) mPlanetMaker.getAngle());

    }

    private void initToolbar() {
        final Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        getSupportActionBar().setHomeButtonEnabled(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(false);
            android.view.WindowInsetsController ic = getWindow().getInsetsController();
            if (ic != null) ic.setSystemBarsAppearance(0, android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
            mDrawerLayout.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets b = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                toolbar.setPadding(0, b.top, 0, 0);
                findViewById(R.id.main_view).setPadding(b.left, 0, b.right, b.bottom);
                mDrawer.setPadding(b.left, b.top, 0, b.bottom);
                return insets;
            });
        }
    }

    private void initDrawer() {
        mDrawerLayout = findViewById(R.id.drawer_layout);

        mDrawerToggle = new ActionBarDrawerToggle(this, mDrawerLayout, R.string.drawer_open, R.string.drawer_close) {

        };

        // Set the drawer toggle as the DrawerListener
        mDrawerLayout.setDrawerListener(mDrawerToggle);

        mDrawer = findViewById(R.id.left_drawer);
        setupDrawerContent(mDrawer);
    }

    @Override
    protected void onPostCreate(Bundle savedInstanceState) {
        Log.d(CLASS_NAME, "onPostCreate");
        super.onPostCreate(savedInstanceState);
        // Sync the toggle state after onRestoreInstanceState has occurred.
        mDrawerToggle.syncState();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        mDrawerToggle.onConfigurationChanged(newConfig);
    }

    @Override
    public void onResume() {


        super.onResume();

        Log.d(getClass().getName(), "onResume");

    }

    @Override
    public void onStop() {

        super.onStop();

//        mPlanetMaker.releaseImgs();

        Log.d(getClass().getName(), "onStop");

    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.menu_main, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        // Handle action bar item clicks here. The action bar will
        // automatically handle clicks on the Home/Up button, so long
        // as you specify a parent activity in AndroidManifest.xml.

        // Pass the event to ActionBarDrawerToggle, if it returns
        // true, then it has handled the app icon touch event
        if (mDrawerToggle.onOptionsItemSelected(item)) {
            return true;
        }

        switch (item.getItemId()) {

            case android.R.id.home:
                mDrawerLayout.openDrawer(GravityCompat.START);
                return true;

            case R.id.action_open_file:
                Intent intent = new Intent();
                // Show only images, no videos or anything else
                intent.setType("image/*");
                intent.setAction(Intent.ACTION_GET_CONTENT);
                // Always show the chooser (if there are multiple options available)
                startActivityForResult(Intent.createChooser(intent, "Select Picture"), PICK_IMAGE_REQUEST);
                return true;

            case R.id.action_save_file:
                requestFileSave();
                return true;

        }

        return super.onOptionsItemSelected(item);
    }


    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {

        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == PICK_IMAGE_REQUEST && resultCode == RESULT_OK && data != null && data.getData() != null) {

            Uri uri = data.getData();
            FileLoader fileLoader = new FileLoader(this, isPano(uri));
            fileLoader.execute(uri);

        }
    }

    /**
     * Converts an Uri to a 'real' file name in order to find out whether the image is a panorama
     * image (file name is starting with 'PANO_')
     * Taken from: https://stackoverflow.com/questions/24322738/android-how-to-get-selected-file-name-from-the-document - Post by cinthiaro
     * @param uri
     * @return
     */
    private boolean isPano(Uri uri) {

        if (uri == null)
            return false;

        String uriString = uri.toString();
        File file = new File(uriString);
        if (file == null)
            return false;

        String path = file.getAbsolutePath();
        String displayName = null;

        if (uriString.startsWith("content://")) {
            Cursor cursor = null;
            try {
                cursor = getContentResolver().query(uri, null, null, null, null);
                if (cursor != null && cursor.moveToFirst()) {
                    int col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (col >= 0)
                        displayName = cursor.getString(col);
                }
            } catch (Exception ignored) {
            } finally {
                if (cursor != null)
                    cursor.close();
            }
        } else if (uriString.startsWith("file://")) {
            displayName = file.getName();
        }

        if (displayName == null)
            return false;

        if (displayName.startsWith(PANO_PREFIX))
            return true;
        else
            return false;


    }

    private void updateImageView(Mat previewImg) {

        Bitmap bm = Bitmap.createBitmap(previewImg.cols(), previewImg.rows(), Bitmap.Config.ARGB_8888);
        Utils.matToBitmap(previewImg, bm);

        mImageView.setImageBitmap(bm);
        mImageView.setBackgroundColor(getResources().getColor(R.color.mainBGColor));

    }

    @Override
    public void onSizeChange(int size) {

        mPlanetMaker.setSize((double) size);

    }

    @Override
    public void onScaleChange(int scale) {

        mPlanetMaker.setScale((double) scale);

    }

    @Override
    public void onAngleChange(int angle) {

        mPlanetMaker.setAngle((double) angle);

    }

    @Override
    public void addAngle(float angle) {

        mPlanetMaker.addAngle(angle);
        tabFragment.setRotateBarValue((int) mPlanetMaker.getAngle());

    }

    @Override
    public void addScaleLog(float scale) {

        mPlanetMaker.addScale(scale);
        tabFragment.setWarpBarValue((int) mPlanetMaker.getSize());

    }

    @Override
    public void onInvertChange(boolean isInverted) {

        mPlanetMaker.invert(isInverted);

    }

    @Override
    public void onFadeChange(boolean isFaded) {

        mPlanetMaker.fade(isFaded);

    }

    @Override
    public void onCrop(RectF rect) {

        mPlanetMaker.setCropRect(rect);

    }


    @Override
    public void onSampleSelected(int id) {

        int imageId = -1;

        switch (id) {
            case R.id.vienna_imagebutton:
                imageId = R.drawable.vienna_1000;
                break;
            case R.id.rome_imagebutton:
                imageId = R.drawable.rome_1000;
                break;
            case R.id.nancy_imagebutton:
                imageId = R.drawable.nancy_1000;
                break;
        }

        resetPlanetValues();

        Bitmap bitmap = BitmapFactory.decodeResource(getResources(), imageId);

        //                TODO: use a resized version here:
        CropImageView view = (CropImageView) findViewById(R.id.cropImageView);
        view.setImageBitmap(bitmap);
        tabFragment.resetCropView(true);

        mPlanetMaker.setInputImage(bitmap, true);

        checkFirstTimeImageOpen();

    }


    private void resetPlanetValues() {

        mPlanetMaker.reset();

        tabFragment.setRotateBarValue((int) mPlanetMaker.getAngle());
        tabFragment.setWarpBarValue((int) mPlanetMaker.getSize());
        tabFragment.setZoomBarValue((int) mPlanetMaker.getScale());
        tabFragment.setInvertPlanetSwitch(mPlanetMaker.getIsPlanetInverted());
        tabFragment.resetCropView(false);

    }

    private void openGallery() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Uri latestUri = null;
            try (Cursor cursor = getContentResolver().query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Images.Media._ID},
                    MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?",
                    new String[]{"%TinyPlanetMaker%"},
                    MediaStore.Images.Media._ID + " DESC")) {
                if (cursor != null && cursor.moveToFirst()) {
                    latestUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)));
                }
            } catch (Exception ignored) {
            }
            if (latestUri == null) {
                showNoFileFoundDialog();
                return;
            }
            Intent intent = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(latestUri, "image/jpeg")
                    .setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivity(intent);
            } catch (ActivityNotFoundException ignored) {
            }
            return;
        }

        int currentApiVersion = android.os.Build.VERSION.SDK_INT;

        if (currentApiVersion >= Build.VERSION_CODES.M)
            requestFileOpen();
        else
            startScan(MENU_ITEM_GALLERY);

    }

    @Override
    public void onMediaScannerConnected() {

        File mediaStorageDir = getMediaStorageDir();

        if (mediaStorageDir == null) {

            showNoFileFoundDialog();
            return;

        }

        String[] files = mediaStorageDir.list();

        if (files == null) {

            showNoFileFoundDialog();
            return;

        }
        else if (files.length == 0) {

            showNoFileFoundDialog();
            return;

        }

        //	    Opens the most recent image:
        Arrays.sort(files);

        String fileName = mediaStorageDir.toString() + "/" + files[files.length - 1];


        mMediaScannerConnection.scanFile(fileName, null);
    }


    private void setupDrawerContent(NavigationView navigationView) {

        navigationView.setNavigationItemSelectedListener(

                new NavigationView.OnNavigationItemSelectedListener() {

                    @Override

                    public boolean onNavigationItemSelected(MenuItem menuItem) {

                        selectDrawerItem(menuItem);
                        return true;

                    }
                });

    }

    private void selectDrawerItem(MenuItem menuItem) {

        switch(menuItem.getItemId()) {

            case R.id.action_share:
                openGallery();
                break;

            case R.id.action_about:
                showAboutDialog();
                break;

            case R.id.action_reset:
                resetPlanetValues();
                break;

            case R.id.action_samples:
                showSamplesFragment();
                break;

            case R.id.action_help:
                showGestureFragment();
                break;


        }

        mDrawerLayout.closeDrawers();

    }

    private void showGestureFragment() {

        if (gestureFragment == null)
            gestureFragment = new GesturesDialogFragment();

        gestureFragment.show(getFragmentManager(), "gesture_fragment");

    }

    private void showSamplesFragment() {

        if (samplesFragment == null)
            samplesFragment = new SamplesFragment();

        samplesFragment.show(getFragmentManager(), "samples_fragment");

    }


    private void showNoFileFoundDialog() {

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setMessage(R.string.no_file_found_msg).setTitle(R.string.no_file_found_title);

        builder.setPositiveButton(R.string.button_ok, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int id) {
            }
        });

        AlertDialog dialog = builder.create();
        dialog.show();

    }

    private void checkFirstTimeImageOpen() {

        SharedPreferences pref = getSharedPreferences("org.hofapps.tinyplanet", Context.MODE_PRIVATE);

        if (pref.getBoolean("firstImageOpen", true))
            showGestureFragment();

        pref.edit().putBoolean("firstImageOpen", false).commit();

    }

    private void startScan(int menuItem) {

        this.mMenuItem = menuItem;

        if(mMediaScannerConnection != null)
            mMediaScannerConnection.disconnect();


        mMediaScannerConnection = new MediaScannerConnection(this, this);
        mMediaScannerConnection.connect();

    }

    @Override
    public void onScanCompleted(String path, Uri uri) {

        try {


            if (uri != null) {
                if (mMenuItem == MENU_ITEM_GALLERY) {

                    Intent intent = new Intent(Intent.ACTION_VIEW);

//                    Note this causes the preview to be pixelated:
//                    intent.setDataAndType(Uri.fromFile(new File(path)), "image/*");
//                    Not pixelated:
                    intent.setDataAndType(uri, "image/jpeg");
                    intent.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(intent);

                }
                else if (mMenuItem == MENU_ITEM_SHARE) {

                    Intent shareIntent = new Intent(Intent.ACTION_SEND);
                    shareIntent.setType("*/*");

                    shareIntent.putExtra(Intent.EXTRA_STREAM, uri);
                    startActivity(shareIntent);
                }


            }
        }
        finally {
            mMediaScannerConnection.disconnect();
            mMediaScannerConnection = null;
        }

    }


    // This method is used to enable file saving in marshmallow (Android 6), since in this version file saving is not allowed without user permission:
    private void requestFileSave() {

        // Check Permissions Now
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ActivityCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            // ask for permission:
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_PERMISSION_WRITE_EXTERNAL_STORAGE);
        }
        else
            saveFile();

    }

    // This method is used to enable file saving in marshmallow (Android 6), since in this version external file opening is not allowed without user permission:
    private void requestFileOpen() {

        // Check Permissions Now
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            // ask for permission:
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQUEST_PERMISSION_READ_EXTERNAL_STORAGE);
        }
        else
            startScan(MENU_ITEM_GALLERY);

    }


    private void saveFile() {


        Uri uri = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? Uri.EMPTY : getOutputMediaFile();

        if (uri != null) {

            FileSaver fileSaver = new FileSaver(this);
            fileSaver.execute(uri);

        }

    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {

        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == REQUEST_PERMISSION_WRITE_EXTERNAL_STORAGE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                saveFile();
            } else {
                showNoSavingPermissionDialog();
            }
        }

        if (requestCode == REQUEST_PERMISSION_READ_EXTERNAL_STORAGE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startScan(MENU_ITEM_GALLERY);;
            } else {
                showNoReadingPermissionDialog();
            }

        }
    }


    private Uri getOutputMediaFile() {

        // Check if we can access the external storage:
        if (!isExternalStorageWritable()) {

            AlertDialog.Builder builder = new AlertDialog.Builder(this);

            builder.setMessage(R.string.external_storage_not_accessible_msg)
                    .setTitle(R.string.external_storage_not_accessible_title);

            AlertDialog dialog = builder.create();

            dialog.show();

            return null;


        }

        // This location works best if you want the created images to be shared
        // between applications and persist after your app has been uninstalled.
        File mediaStorageDir = getMediaStorageDir();
        // Create the storage directory if it does not exist
        if (!mediaStorageDir.exists()) {
            if (!mediaStorageDir.mkdirs()) {
//	            Log.d("TinyPlanet", "failed to create directory");
                return null;
            }
        }

        // Create a media file name
        String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
        File mediaFile;
        mediaFile = new File(mediaStorageDir.getPath() + File.separator + "IMG_" + timeStamp + ".jpg");

        Uri uri = Uri.fromFile(mediaFile);

        return uri;

    }

    private File getMediaStorageDir() {

        File mediaStorageDir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_PICTURES), "TinyPlanetMaker");

        // Create the storage directory if it does not exist
        if (! mediaStorageDir.exists()){
            if (! mediaStorageDir.mkdirs()){
                return null;
            }
        }

        return mediaStorageDir;
    }

    /* Checks if external storage is available for read and write */
    private boolean isExternalStorageWritable() {

        String state = Environment.getExternalStorageState();
        if (Environment.MEDIA_MOUNTED.equals(state)) {
            return true;
        }
        return false;

    }

    // cannot save image dialog:

    private void showNoSavingPermissionDialog() {

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setMessage(R.string.no_saving_permission_msg).setTitle(R.string.no_permission_title);
        AlertDialog dialog = builder.create();
        dialog.show();

    }

    private void showNoReadingPermissionDialog() {

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setMessage(R.string.no_reading_permission_msg).setTitle(R.string.no_permission_title);
        AlertDialog dialog = builder.create();
        dialog.show();

    }

    // About dialog:

    private void showAboutDialog() {

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setMessage(R.string.about_msg).setTitle(R.string.action_help_about_title);
//        builder.setIcon(R.drawable.icon_small);


        builder.setPositiveButton(R.string.button_ok, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int id) {
            }
        });

        AlertDialog dialog = builder.create();
//        dialog.setFeatureDrawable(Window.FEATURE_LEFT_ICON, R.drawable.tiny_planet_gray_300px);
//        dialog.setIcon(R.drawable.icon_small);
        dialog.show();

    }

    private void showFirstTimeDialog() {

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setMessage(R.string.firsttime_dialog_msg).setTitle(R.string.firsttime_dialog_title);
//        builder.setIcon(R.drawable.icon_small);

        builder.setPositiveButton(R.string.button_ok, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int id) {
                // User clicked OK button
                showSamplesFragment();
            }
        });
        builder.setNegativeButton(R.string.button_cancel, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int id) {
                // User cancelled the dialog
            }
        });


        AlertDialog dialog = builder.create();
//        dialog.setFeatureDrawable(Window.FEATURE_LEFT_ICON, R.drawable.tiny_planet_gray_300px);
//        dialog.setIcon(R.drawable.icon_small);
        dialog.show();

    }



    private class FileLoader extends AsyncTask<Uri, Void, Bitmap[]> {

        private Context mContext;
        private boolean mIsPano;
        private ProgressDialog mProgressDialog;

        public FileLoader(Context context, boolean isPano) {

            mContext = context;
            mIsPano = isPano;

            resetPlanetValues();

        }

        @Override
        protected void onPreExecute() {

            mProgressDialog = new ProgressDialog(mContext);
            mProgressDialog.setProgressStyle(ProgressDialog.STYLE_SPINNER);
            mProgressDialog.setMessage(getResources().getString(R.string.file_load_text));
            mProgressDialog.setIndeterminate(true);
            mProgressDialog.setCancelable(false);
            mProgressDialog.show();

        }

        @Override
        protected Bitmap[] doInBackground(Uri... params) {

            try (AssetFileDescriptor fd1 = getContentResolver().openAssetFileDescriptor(params[0], "r");
                 AssetFileDescriptor fd2 = getContentResolver().openAssetFileDescriptor(params[0], "r")) {
                if (fd1 != null && fd2 != null) {
                    return new Bitmap[]{
                            ImageReader.decodeSampledBitmap(fd1, MAX_IMG_SIZE, MAX_IMG_SIZE),
                            ImageReader.decodeSampledBitmap(fd2, 500, 500)
                    };
                }
            } catch (IOException e) {
                e.printStackTrace();
            }

            return null;
        }

        protected void onPostExecute(final Bitmap[] bitmap) {

            if (bitmap == null) {
                mProgressDialog.dismiss();
                return;
            }

            if (mPlanetMaker != null)
                mPlanetMaker.setInputImage(bitmap[0], mIsPano);

            CropImageView view = findViewById(R.id.cropImageView);
            view.setImageBitmap(bitmap[1]);
            tabFragment.resetCropView(mIsPano);

            mPlanetMaker.computePlanet();

            checkFirstTimeImageOpen();

            mProgressDialog.dismiss();

        }


    }

    private class FileSaver extends AsyncTask<Uri, Void, String> {

        private ProgressDialog mProgressDialog;
        private Context mContext;

        private FileSaver(Context context) {

            mContext = context;

        }

        @Override
        protected void onPreExecute() {

            mProgressDialog = new ProgressDialog(mContext);
            mProgressDialog.setProgressStyle(ProgressDialog.STYLE_SPINNER);
            mProgressDialog.setMessage(getResources().getString(R.string.file_save_text));
            mProgressDialog.setIndeterminate(true);
            mProgressDialog.setCancelable(false);
            mProgressDialog.show();

        }

        @Override
        protected String doInBackground(Uri... uris) {

            if (uris[0] == null)
                return null;

            if (mPlanetMaker == null)
                return null;

            Mat planet = mPlanetMaker.getFullResPlanet();

            if (planet == null) {
                return null;
            }

            Imgproc.cvtColor(planet, planet, Imgproc.COLOR_BGR2RGB);

            MatOfInt params = new MatOfInt();
            params.fromArray(Imgcodecs.IMWRITE_JPEG_QUALITY, 100);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MatOfByte buf = new MatOfByte();
                boolean imgSaved = Imgcodecs.imencode(".jpg", planet, buf, params);
                planet.release();
                byte[] bytes = imgSaved ? buf.toArray() : null;
                buf.release();
                if (bytes == null) return "";
                ContentValues values = new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME,
                        "IMG_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".jpg");
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/TinyPlanetMaker");
                Uri itemUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                if (itemUri == null) return "";
                try (OutputStream out = getContentResolver().openOutputStream(itemUri)) {
                    if (out != null) {
                        out.write(bytes);
                        return itemUri.toString();
                    }
                } catch (IOException ignored) {
                }
                getContentResolver().delete(itemUri, null, null);
                return "";
            }

            final File outFile = new File(uris[0].getPath());
            boolean imgSaved = Imgcodecs.imwrite(outFile.toString(), planet, params);
            planet.release();
            return imgSaved ? outFile.getAbsolutePath() : "";

        }

        @Override
        protected void onPostExecute(String path) {

            if (path != null) {
                if (!path.isEmpty()) {

//                    MediaScannerConnection.scanFile(mContext,
//                            new String[]{path}, null,
//                            new MediaScannerConnection.OnScanCompletedListener() {
//
//                                public void onScanCompleted(String path, Uri uri) {
//                                }
//                            });

                    final String p = path;

                    Snackbar.make(findViewById(R.id.main_view), R.string.snackbar_msg_text, Snackbar.LENGTH_LONG    )
                            .setAction("OPEN", new View.OnClickListener() {
                                @Override
                                public void onClick(View view) {

                                    Uri viewUri = p.startsWith("content://")
                                            ? Uri.parse(p)
                                            : Uri.fromFile(new File(p));
                                    Intent intent = new Intent(Intent.ACTION_VIEW);
//                                    intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
                                    intent.setDataAndType(viewUri, "image/jpeg");
                                    intent.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                    try {
                                        startActivity(intent);
                                    }
                                    catch (ActivityNotFoundException e) {
//                                        Crashlytics.logException(e);
//                                        Helper.showActivityNotFoundAlert(mContext);
                                    }
                                }
                            })
                            .show();
//                }

//                    Snackbar snackbar = Snackbar.make(findViewById(R.id.main_view),
//                            R.string.snackbar_msg_text, Snackbar.LENGTH_LONG);
//                    snackbar.setAction(R.string.snackbar_button_text, new View.OnClickListener() {
//                        @Override
//                        public void onClick(View v) {
//                            openGallery();
//                        }
//                    });
//                    snackbar.show();

                }
            }

            if (mProgressDialog != null)
                mProgressDialog.dismiss();

        }
    }

}
