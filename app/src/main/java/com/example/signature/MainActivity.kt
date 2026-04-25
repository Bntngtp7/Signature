package com.example.signature

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import java.io.File
import java.math.BigInteger
import java.security.MessageDigest

class MainActivity : AppCompatActivity() {

    // Parameter Ring (seperti di Python)
    private val N = 257
    private val G = 3

    private var selectedPdfUri: Uri? = null

    private lateinit var tvSelectedFile: TextView
    private lateinit var tvResult: TextView
    private lateinit var layoutSignForm: LinearLayout
    private lateinit var layoutVerifyForm: LinearLayout
    private lateinit var etNama: EditText
    private lateinit var etNim: EditText
    private lateinit var etPosisi: EditText
    private lateinit var etPrivateKey: EditText

    // Launcher untuk Implicit Intent (Memilih File PDF)
    private val pdfPickerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            selectedPdfUri = result.data?.data
            val fileName = getFileName(selectedPdfUri!!)
            tvSelectedFile.text = "File: $fileName"
            tvResult.text = ""
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Inisialisasi PDFBox (Wajib dipanggil sekali)
        PDFBoxResourceLoader.init(applicationContext)

        tvSelectedFile = findViewById(R.id.tvSelectedFile)
        tvResult = findViewById(R.id.tvResult)
        layoutSignForm = findViewById(R.id.layoutSignForm)
        layoutVerifyForm = findViewById(R.id.layoutVerifyForm)
        etNama = findViewById(R.id.etNama)
        etNim = findViewById(R.id.etNim)
        etPosisi = findViewById(R.id.etPosisi)
        etPrivateKey = findViewById(R.id.etPrivateKey)

        findViewById<Button>(R.id.btnSelectPdf).setOnClickListener { pickPdfFile() }

        val rgMode = findViewById<RadioGroup>(R.id.rgMode)
        rgMode.setOnCheckedChangeListener { _, checkedId ->
            if (checkedId == R.id.rbSign) {
                layoutSignForm.visibility = View.VISIBLE
                layoutVerifyForm.visibility = View.GONE
            } else {
                layoutSignForm.visibility = View.GONE
                layoutVerifyForm.visibility = View.VISIBLE
            }
        }

        findViewById<Button>(R.id.btnProses).setOnClickListener {
            if (selectedPdfUri == null) {
                Toast.makeText(this, "Pilih file PDF terlebih dahulu!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (findViewById<RadioButton>(R.id.rbSign).isChecked) {
                prosesSign()
            } else {
                prosesVerify()
            }
        }
    }

    private fun pickPdfFile() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "application/pdf"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        pdfPickerLauncher.launch(Intent.createChooser(intent, "Pilih Dokumen PDF"))
    }

    // ================== UTIL ==================
    private fun randomKey(length: Int = 12): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        return (1..length).map { chars.random() }.joinToString("")
    }

    private fun keyToNumber(k: String): Int {
        return k.sumOf { it.code } % N
    }

    private fun hashFileRaw(uri: Uri): Int {
        contentResolver.openInputStream(uri)?.use { inputStream ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(8192)
            var bytesRead: Int
            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                digest.update(buffer, 0, bytesRead)
            }
            val hashBytes = digest.digest()
            val hexString = hashBytes.joinToString("") { "%02x".format(it) }
            val bigInt = BigInteger(hexString, 16)
            return bigInt.mod(BigInteger.valueOf(N.toLong())).toInt()
        }
        return 0
    }

    // ================== SIGN ==================
    private fun prosesSign() {
        try {
            val nama = etNama.text.toString()
            val nim = etNim.text.toString()
            val posisi = etPosisi.text.toString()

            if (nama.isEmpty() || nim.isEmpty()) {
                Toast.makeText(this, "Lengkapi data penanda tangan!", Toast.LENGTH_SHORT).show()
                return
            }

            val privKey = randomKey()
            val h = hashFileRaw(selectedPdfUri!!)
            val s = (h * keyToNumber(privKey)) % N
            val signerData = "$nama ($nim) posisi $posisi"

            // Baca PDF menggunakan PDFBox
            val inputStream = contentResolver.openInputStream(selectedPdfUri!!)
            val document = PDDocument.load(inputStream)

            // Tambahkan Metadata Custom
            var info = document.documentInformation
            if (info == null) {
                info = PDDocumentInformation()
                document.documentInformation = info
            }

            info.setCustomMetadataValue("Hash", h.toString())
            info.setCustomMetadataValue("Signature", s.toString())
            info.setCustomMetadataValue("Signers", signerData)

            // Simpan ke direktori Documents (Bisa diakses dari File Manager)
            val outputDir = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
            val fileName = "Signed_${System.currentTimeMillis()}.pdf"
            val outFile = File(outputDir, fileName)

            document.save(outFile)
            document.close()

            tvResult.text = "BERHASIL DITANDATANGANI!\n\nDisimpan di:\n${outFile.absolutePath}\n\nPRIVATE KEY ANDA:\n$privKey\n(Simpan key ini untuk verifikasi)"

        } catch (e: Exception) {
            tvResult.text = "Error saat menandatangani: ${e.message}"
            e.printStackTrace()
        }
    }

    // ================== VERIFY ==================
    private fun prosesVerify() {
        try {
            val privKey = etPrivateKey.text.toString().trim()
            if (privKey.isEmpty()) {
                Toast.makeText(this, "Masukkan private key!", Toast.LENGTH_SHORT).show()
                return
            }

            val inputStream = contentResolver.openInputStream(selectedPdfUri!!)
            val document = PDDocument.load(inputStream)
            val info = document.documentInformation

            if (info == null) {
                tvResult.text = "GAGAL VERIFIKASI\nFile tidak memiliki metadata tanda tangan."
                document.close()
                return
            }

            val hStr = info.getCustomMetadataValue("Hash")
            val sStr = info.getCustomMetadataValue("Signature")
            val signers = info.getCustomMetadataValue("Signers")

            if (hStr == null || sStr == null) {
                tvResult.text = "GAGAL VERIFIKASI\nMetadata Hash atau Signature tidak ditemukan."
                document.close()
                return
            }

            val h = hStr.toInt()
            val s = sStr.toInt()

            val check = (h * keyToNumber(privKey)) % N

            if (check == s) {
                tvResult.text = "TERVERIFIKASI ✓\n\nPenanda Tangan:\n$signers"
            } else {
                tvResult.text = "KUNCI SALAH ATAU FILE TELAH DIMODIFIKASI ❌"
            }

            document.close()

        } catch (e: Exception) {
            tvResult.text = "Error saat verifikasi: ${e.message}"
            e.printStackTrace()
        }
    }

    // Mendapatkan nama asli dari URI file
    private fun getFileName(uri: Uri): String {
        var result: String? = null
        if (uri.scheme == "content") {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index != -1) result = cursor.getString(index)
                }
            }
        }
        if (result == null) {
            result = uri.path
            val cut = result?.lastIndexOf('/') ?: -1
            if (cut != -1) {
                result = result?.substring(cut + 1)
            }
        }
        return result ?: "unknown.pdf"
    }
}