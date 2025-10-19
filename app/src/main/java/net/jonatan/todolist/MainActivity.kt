package net.jonatan.todolist

import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {
    private lateinit var dbHelper: ConexionSQLite
    private lateinit var recyclerTareas: RecyclerView
    private lateinit var adapter: TareaAdapter
    private var listaTareas: List<Tarea> = emptyList()
    private lateinit var etBusqueda: EditText
    private lateinit var btnAgregar: ImageButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        dbHelper = ConexionSQLite(this)
        recyclerTareas = findViewById(R.id.recycler_tareas)
        etBusqueda = findViewById(R.id.et_busqueda)
        btnAgregar = findViewById(R.id.btn_agregar)

        recyclerTareas.layoutManager = LinearLayoutManager(this)

        // REQUERIMIENTO D: Configurar búsqueda
        configurarBusqueda()

        // REQUERIMIENTO A: Configurar botón agregar
        btnAgregar.setOnClickListener {
            mostrarDialogoNuevaTarea()
        }

        lifecycleScope.launch {
            if (!tareaExisteAsync("Tarea 1")) {
                insertarTareaAsync("Tarea 1", "Descripción 1")
            }
            if (!tareaExisteAsync("Tarea 2")) {
                insertarTareaAsync("Tarea 2", "Descripción 2")
            }
            actualizarLista()
        }
    }

    // REQUERIMIENTO A: Mostrar diálogo para nueva tarea
    private fun mostrarDialogoNuevaTarea() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_nueva_tarea)
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )

        val etTitulo = dialog.findViewById<TextInputEditText>(R.id.et_titulo_nueva)
        val etDescripcion = dialog.findViewById<TextInputEditText>(R.id.et_descripcion_nueva)
        val btnGuardar = dialog.findViewById<Button>(R.id.btn_guardar)
        val btnCancelar = dialog.findViewById<Button>(R.id.btn_cancelar)

        // REQUERIMIENTO B: Posicionar cursor en el título al abrir
        etTitulo.requestFocus()

        btnCancelar.setOnClickListener {
            dialog.dismiss()
        }

        btnGuardar.setOnClickListener {
            val titulo = etTitulo.text.toString().trim()
            val descripcion = etDescripcion.text.toString().trim()

            // REQUERIMIENTO C: Validaciones
            if (titulo.isEmpty()) {
                etTitulo.error = "El título es requerido"
                etTitulo.requestFocus()
                return@setOnClickListener
            }

            if (descripcion.isEmpty()) {
                etDescripcion.error = "La descripción es requerida"
                etDescripcion.requestFocus()
                return@setOnClickListener
            }

            // Guardar tarea con estado pendiente por defecto (0)
            lifecycleScope.launch {
                insertarTareaAsync(titulo, descripcion)

                // REQUERIMIENTO B: Limpiar cajas y posicionar cursor
                runOnUiThread {
                    etTitulo.text?.clear()
                    etDescripcion.text?.clear()
                    etTitulo.requestFocus()

                    Toast.makeText(
                        this@MainActivity,
                        "Tarea guardada exitosamente",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                actualizarLista()
                dialog.dismiss()
            }
        }

        dialog.show()
    }

    // REQUERIMIENTO D: Configurar búsqueda por título o estado
    private fun configurarBusqueda() {
        etBusqueda.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filtrarTareas(s.toString())
            }

            override fun afterTextChanged(s: Editable?) {}
        })
    }

    // REQUERIMIENTO D: Filtrar tareas por título o estado
    private fun filtrarTareas(query: String) {
        val queryLower = query.lowercase().trim()

        if (queryLower.isEmpty()) {
            actualizarAdaptador(listaTareas)
            return
        }

        val tareasFiltradas = listaTareas.filter { tarea ->
            // Buscar por título
            tarea.titulo.lowercase().contains(queryLower) ||
                    // Buscar por estado
                    (queryLower == "completado" && tarea.completada) ||
                    (queryLower == "pendiente" && !tarea.completada) ||
                    (queryLower.startsWith("comp") && tarea.completada) ||
                    (queryLower.startsWith("pend") && !tarea.completada)
        }

        actualizarAdaptador(tareasFiltradas)
    }

    private fun actualizarAdaptador(tareas: List<Tarea>) {
        adapter = TareaAdapter(tareas) { tarea, completada ->
            toggleEstado(tarea.id, completada)
        }
        recyclerTareas.adapter = adapter
    }

    private suspend fun tareaExisteAsync(titulo: String): Boolean {
        return withContext(Dispatchers.IO) {
            dbHelper.readableDatabase.use { db ->
                val cursor = db.rawQuery(
                    "SELECT COUNT(*) FROM ${ConexionSQLite.TABLE_NAME} WHERE ${ConexionSQLite.COLUMN_TITULO} = ?",
                    arrayOf(titulo)
                )
                cursor.moveToFirst()
                val count = cursor.getInt(0)
                cursor.close()
                count > 0
            }
        }
    }

    private fun actualizarLista() {
        lifecycleScope.launch {
            listaTareas = obtenerTareasAsync()
            runOnUiThread {
                actualizarAdaptador(listaTareas)
            }
        }
    }

    private fun toggleEstado(id: Int, completada: Boolean) {
        lifecycleScope.launch {
            actualizarEstadoAsync(id, if (completada) 1 else 0)
            actualizarLista()
        }
    }

    private suspend fun actualizarEstadoAsync(id: Int, estado: Int) {
        withContext(Dispatchers.IO) {
            dbHelper.writableDatabase.use { db ->
                dbHelper.actualizarEstadoTarea(db, id, estado)
            }
        }
    }

    private suspend fun insertarTareaAsync(titulo: String, descripcion: String) {
        withContext(Dispatchers.IO) {
            dbHelper.writableDatabase.use { db ->
                // REQUERIMIENTO C: Estado pendiente por defecto (0)
                dbHelper.insertarTarea(db, titulo, descripcion, 0)
            }
        }
    }

    private suspend fun obtenerTareasAsync(): List<Tarea> {
        return withContext(Dispatchers.IO) {
            dbHelper.readableDatabase.use { db ->
                dbHelper.obtenerTodasTareas(db)
            }
        }
    }

    class TareaAdapter(
        private val tareas: List<Tarea>,
        private val onToggle: (Tarea, Boolean) -> Unit
    ) : RecyclerView.Adapter<TareaAdapter.TareaViewHolder>() {

        class TareaViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val cbCompletada: CheckBox = view.findViewById(R.id.cb_completada)
            val tvTitulo: TextView = view.findViewById(R.id.tv_titulo)
            val tvDescripcion: TextView = view.findViewById(R.id.tv_descripcion)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TareaViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_tarea, parent, false)
            return TareaViewHolder(view)
        }

        override fun onBindViewHolder(holder: TareaViewHolder, position: Int) {
            val tarea = tareas[position]
            holder.tvTitulo.text = tarea.titulo
            holder.tvDescripcion.text = tarea.descripcion
            holder.cbCompletada.isChecked = tarea.completada

            holder.cbCompletada.buttonTintList = if (tarea.completada)
                ColorStateList.valueOf(Color.parseColor("#007d4d"))
            else
                ColorStateList.valueOf(Color.GRAY)

            holder.cbCompletada.text = if (tarea.completada) "Completado" else "Pendiente"

            holder.cbCompletada.setTextColor(
                if (tarea.completada)
                    Color.parseColor("#007d4d")
                else
                    Color.parseColor("#FF9800")
            )

            holder.cbCompletada.setOnCheckedChangeListener { _, isChecked ->
                onToggle(tarea, isChecked)
            }
        }

        override fun getItemCount() = tareas.size
    }
}