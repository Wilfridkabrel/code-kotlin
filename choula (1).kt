package com.example.gestionnotes

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Modèle de données Etudiant
data class Etudiant(
    var nom: String,
    var note: Double
) {
    var grade: String = calculerGrade(note)
        private set

    private fun calculerGrade(note: Double): String {
        return when {
            note >= 97 -> "A+"
            note >= 93 -> "A"
            note >= 90 -> "A-"
            note >= 87 -> "B+"
            note >= 83 -> "B"
            note >= 80 -> "B-"
            note >= 77 -> "C+"
            note >= 73 -> "C"
            note >= 70 -> "C-"
            note >= 67 -> "D+"
            note >= 63 -> "D"
            note >= 60 -> "D-"
            else -> "F"
        }
    }

    fun setNote(note: Double) {
        this.note = note
        this.grade = calculerGrade(note)
    }
}

// Adapter pour RecyclerView
class EtudiantAdapter(private val etudiants: List<Etudiant>) :
    RecyclerView.Adapter<EtudiantAdapter.ViewHolder>() {

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val text1: TextView = itemView.findViewById(android.R.id.text1)
        val text2: TextView = itemView.findViewById(android.R.id.text2)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(android.R.layout.simple_list_item_2, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val etudiant = etudiants[position]

        holder.text1.apply {
            text = etudiant.nom
            setTextColor(android.graphics.Color.BLACK)
            textSize = 16f
        }

        holder.text2.apply {
            text = String.format("Note: %.2f - Grade: %s", etudiant.note, etudiant.grade)
            setTextColor(android.graphics.Color.DKGRAY)
            textSize = 14f
        }
    }

    override fun getItemCount() = etudiants.size
}

// Activité principale
class MainActivity : AppCompatActivity() {

    private lateinit var btnImporter: Button
    private lateinit var btnExporter: Button
    private lateinit var txtNomFichier: TextView
    private lateinit var recyclerEtudiants: RecyclerView

    private val listeEtudiants = mutableListOf<Etudiant>()
    private lateinit var adapter: EtudiantAdapter
    private var fichierUri: Uri? = null

    // Permission launcher pour Android 6+
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.entries.all { it.value }
        if (allGranted) {
            Toast.makeText(this, "Permissions accordées", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Permissions nécessaires pour l'application", Toast.LENGTH_LONG)
                .show()
        }
    }

    // File picker launcher
    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            fichierUri = it
            txtNomFichier.text = "Fichier: ${getFileName(it)}"
            lireFichierCSV(it)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initViews()
        setupListeners()
        verifierPermissions()
    }

    private fun initViews() {
        btnImporter = findViewById(R.id.btn_importer)
        btnExporter = findViewById(R.id.btn_exporter)
        txtNomFichier = findViewById(R.id.txt_nom_fichier)
        recyclerEtudiants = findViewById(R.id.recycler_etudiants)

        recyclerEtudiants.layoutManager = LinearLayoutManager(this)
        adapter = EtudiantAdapter(listeEtudiants)
        recyclerEtudiants.adapter = adapter
    }

    private fun setupListeners() {
        btnImporter.setOnClickListener {
            ouvrirChoixFichier()
        }

        btnExporter.setOnClickListener {
            exporterFichier()
        }
    }

    private fun verifierPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+ : permissions différentes pour le stockage
            Toast.makeText(this, "Permissions gérées automatiquement", Toast.LENGTH_SHORT).show()
        } else {
            // Android 12 et inférieur
            val permissions = mutableListOf(
                android.Manifest.permission.READ_EXTERNAL_STORAGE,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            ).filter {
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
            }

            if (permissions.isNotEmpty()) {
                requestPermissionLauncher.launch(permissions.toTypedArray())
            } else {
                Toast.makeText(this, "Permissions déjà accordées", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun ouvrirChoixFichier() {
        filePickerLauncher.launch("text/csv")
    }

    private fun getFileName(uri: Uri): String {
        var result: String? = null
        if (uri.scheme == "content") {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    result = cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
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
        return result ?: "fichier_inconnu"
    }

    private fun lireFichierCSV(uri: Uri) {
        try {
            listeEtudiants.clear()

            contentResolver.openInputStream(uri)?.use { inputStream ->
                BufferedReader(InputStreamReader(inputStream)).use { reader ->
                    var ligne: String?
                    var premiereLigne = true

                    while (reader.readLine().also { ligne = it } != null) {
                        if (premiereLigne) {
                            premiereLigne = false
                            continue // Ignore l'en-tête
                        }

                        if (ligne.isNullOrBlank()) continue

                        // Séparateur = point-virgule
                        val colonnes = ligne.split(";")

                        if (colonnes.size >= 2) {
                            val nom = colonnes[0].trim()
                            // Remplacer la virgule décimale par un point si nécessaire
                            val noteStr = colonnes[1].trim().replace(",", ".")

                            try {
                                val note = noteStr.toDouble()
                                listeEtudiants.add(Etudiant(nom, note))
                            } catch (e: NumberFormatException) {
                                Toast.makeText(this, "Note invalide: $noteStr", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }

            adapter.notifyDataSetChanged()

            if (listeEtudiants.isNotEmpty()) {
                recyclerEtudiants.visibility = View.VISIBLE
                btnExporter.visibility = View.VISIBLE
                Toast.makeText(this, "${listeEtudiants.size} étudiants chargés", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Aucun étudiant chargé", Toast.LENGTH_LONG).show()
            }

        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Erreur: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun exporterFichier() {
        try {
            // Créer le fichier CSV de sortie
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val fileName = "Notes_Grades_$timeStamp.csv"

            val dossier = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val file = File(dossier, fileName)

            FileOutputStream(file).use { fos ->
                OutputStreamWriter(fos).use { writer ->
                    // Écrire l'en-tête
                    writer.write("Nom,Note,Grade\n")

                    // Écrire les données
                    for (etudiant in listeEtudiants) {
                        writer.write("${etudiant.nom},${etudiant.note},${etudiant.grade}\n")
                    }
                }
            }

            Toast.makeText(this, "Fichier exporté: ${file.absolutePath}", Toast.LENGTH_LONG).show()

        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Erreur d'export: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}