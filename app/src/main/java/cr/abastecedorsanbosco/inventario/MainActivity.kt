package cr.abastecedorsanbosco.inventario

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import org.json.JSONArray
import org.json.JSONObject

private val Cream = Color(0xFFFAF5E9)
private val Paper = Color(0xFFFFFCF5)
private val Coffee = Color(0xFF6D4C35)
private val Latte = Color(0xFFD8C2A5)
private val Ink = Color(0xFF493729)
private val Muted = Color(0xFF927B65)

data class Product(val id: Long = 0, val barcode: String, val name: String, val brand: String, val quantity: Int, val price: Double)

class InventoryDb(context: android.content.Context) : SQLiteOpenHelper(context, "san_bosco.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE products(id INTEGER PRIMARY KEY AUTOINCREMENT, barcode TEXT UNIQUE, name TEXT NOT NULL, brand TEXT, quantity INTEGER NOT NULL, price REAL NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    fun all(): List<Product> {
        val result = mutableListOf<Product>()
        readableDatabase.rawQuery("SELECT * FROM products ORDER BY name COLLATE NOCASE", null).use { c ->
            while (c.moveToNext()) result += Product(c.getLong(0), c.getString(1) ?: "", c.getString(2), c.getString(3) ?: "", c.getInt(4), c.getDouble(5))
        }
        return result
    }
    fun save(p: Product) {
        val v = ContentValues().apply { put("barcode", p.barcode); put("name", p.name); put("brand", p.brand); put("quantity", p.quantity); put("price", p.price) }
        if (p.id == 0L) writableDatabase.insertWithOnConflict("products", null, v, SQLiteDatabase.CONFLICT_REPLACE)
        else writableDatabase.update("products", v, "id=?", arrayOf(p.id.toString()))
    }
    fun delete(id: Long) { writableDatabase.delete("products", "id=?", arrayOf(id.toString())) }
    fun replace(items: List<Product>) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete("products", null, null)
            items.forEach { p -> val v=ContentValues().apply { put("barcode",p.barcode); put("name",p.name); put("brand",p.brand); put("quantity",p.quantity); put("price",p.price) }; writableDatabase.insertWithOnConflict("products",null,v,SQLiteDatabase.CONFLICT_REPLACE) }
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
    }
}

class MainActivity : ComponentActivity() {
    private lateinit var db: InventoryDb
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = InventoryDb(this)
        setContent { MaterialTheme(colorScheme = lightColorScheme(primary=Coffee, secondary=Latte, background=Cream, surface=Paper, onPrimary=Color.White, onSurface=Ink)) { InventoryScreen(db) } }
    }
}

@Composable
private fun InventoryScreen(db: InventoryDb) {
    var products by remember { mutableStateOf(db.all()) }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Product?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val context = LocalContext.current
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching {
            val arr = JSONArray()
            products.forEach { p -> arr.put(JSONObject().put("barcode",p.barcode).put("name",p.name).put("brand",p.brand).put("quantity",p.quantity).put("price",p.price)) }
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(arr.toString(2)) }
                ?: error("No se pudo escribir el archivo")
            message = "Respaldo exportado correctamente."
        }.onFailure { message = "Error al exportar: ${it.localizedMessage}" }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: error("No se pudo leer el archivo")
            val arr = JSONArray(raw)
            val restored = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Product(barcode=o.optString("barcode"),name=o.getString("name"),brand=o.optString("brand"),quantity=o.optInt("quantity"),price=o.optDouble("price"))
            }
            db.replace(restored)
            products = db.all()
            message = "Se importaron ${restored.size} productos correctamente."
        }.onFailure { message = "Archivo inválido o incompatible: ${it.localizedMessage}" }
    }
    val filtered = products.filter { it.name.contains(query,true) || it.brand.contains(query,true) || it.barcode.contains(query) }
    Column(Modifier.fillMaxSize().background(Cream).padding(18.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ABASTECEDOR", color=Coffee, style=MaterialTheme.typography.labelLarge, fontWeight=FontWeight.Bold)
                Text("San Bosco", color=Ink, style=MaterialTheme.typography.headlineMedium, fontWeight=FontWeight.ExtraBold)
                Text("Control de inventario", color=Muted, style=MaterialTheme.typography.bodyMedium)
            }
            Box(Modifier.size(54.dp).background(Latte, RoundedCornerShape(18.dp)), contentAlignment=Alignment.Center) { Text("🛒", style=MaterialTheme.typography.headlineMedium) }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            StatCard("Productos", products.size.toString(), Modifier.weight(1f))
            StatCard("Unidades", products.sumOf { it.quantity }.toString(), Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(query, { query=it }, Modifier.fillMaxWidth(), placeholder={Text("Buscar por nombre, marca o código")}, singleLine=true, shape=RoundedCornerShape(16.dp), colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Coffee, unfocusedBorderColor=Latte))
        Spacer(Modifier.height(10.dp))
        Button(onClick={editing=null;showForm=true}, Modifier.fillMaxWidth().height(50.dp), shape=RoundedCornerShape(15.dp), colors=ButtonDefaults.buttonColors(containerColor=Coffee)) { Text("+  Agregar producto", fontWeight=FontWeight.Bold) }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick={export.launch("inventario-san-bosco.json")}, Modifier.weight(1f), colors=ButtonDefaults.outlinedButtonColors(contentColor=Coffee)) { Text("Exportar") }
            OutlinedButton(onClick={import.launch(arrayOf("application/json","text/json"))}, Modifier.weight(1f), colors=ButtonDefaults.outlinedButtonColors(contentColor=Coffee)) { Text("Importar") }
        }
        if (message.isNotBlank()) { Text(message, color=Muted, style=MaterialTheme.typography.bodySmall, modifier=Modifier.padding(vertical=6.dp)) }
        Spacer(Modifier.height(8.dp))
        Text("Inventario", color=Ink, style=MaterialTheme.typography.titleLarge, fontWeight=FontWeight.Bold)
        if (filtered.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment=Alignment.Center) { Text(if(products.isEmpty()) "Aún no hay productos. Agrega el primero." else "No se encontraron productos.", color=Muted) }
        else LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp), contentPadding=PaddingValues(vertical=8.dp)) {
            items(filtered, key={it.id}) { p ->
                Card(Modifier.fillMaxWidth().clickable { editing=p;showForm=true }, colors=CardDefaults.cardColors(containerColor=Paper), shape=RoundedCornerShape(16.dp), elevation=CardDefaults.cardElevation(1.dp)) {
                    Row(Modifier.padding(14.dp), verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, color=Ink, fontWeight=FontWeight.Bold)
                            Text(listOf(p.brand,p.barcode).filter{it.isNotBlank()}.joinToString(" · "), color=Muted, style=MaterialTheme.typography.bodySmall)
                            Text("Cantidad: ${p.quantity}", color=Coffee, style=MaterialTheme.typography.bodySmall)
                        }
                        Text("₡${"%,.0f".format(p.price)}", color=Coffee, fontWeight=FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
    if(showForm) ProductDialog(editing, onDismiss={showForm=false}, onSave={ p -> db.save(p);products=db.all();showForm=false }, onDelete={ p -> db.delete(p.id);products=db.all();showForm=false })
}

@Composable
private fun StatCard(label:String,value:String,modifier:Modifier=Modifier) {
    Card(modifier, colors=CardDefaults.cardColors(containerColor=Paper), shape=RoundedCornerShape(15.dp)) {
        Column(Modifier.padding(14.dp)) { Text(label,color=Muted,style=MaterialTheme.typography.bodySmall); Text(value,color=Coffee,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold) }
    }
}

@Composable
private fun ProductDialog(product:Product?,onDismiss:()->Unit,onSave:(Product)->Unit,onDelete:(Product)->Unit) {
    var barcode by remember { mutableStateOf(product?.barcode ?: "") }
    var name by remember { mutableStateOf(product?.name ?: "") }
    var brand by remember { mutableStateOf(product?.brand ?: "") }
    var quantity by remember { mutableStateOf(product?.quantity?.toString() ?: "1") }
    var price by remember { mutableStateOf(product?.price?.toString() ?: "") }
    AlertDialog(onDismissRequest=onDismiss, containerColor=Paper, title={Text(if(product==null) "Nuevo producto" else "Editar producto",color=Coffee,fontWeight=FontWeight.Bold)}, text={
        Column(verticalArrangement=Arrangement.spacedBy(7.dp)) {
            FormField("Código de barras",barcode,{barcode=it})
            FormField("Nombre del producto",name,{name=it})
            FormField("Marca",brand,{brand=it})
            FormField("Cantidad",quantity,{quantity=it},true)
            FormField("Precio (₡)",price,{price=it},true)
        }
    }, confirmButton={ TextButton(onClick={ if(name.isNotBlank() && (quantity.toIntOrNull() ?: 0)>=0 && (price.toDoubleOrNull() ?: -1.0)>=0) onSave(Product(product?.id ?: 0,barcode.trim(),name.trim(),brand.trim(),quantity.toInt(),price.toDouble())) }) { Text("Guardar",color=Coffee,fontWeight=FontWeight.Bold) } }, dismissButton={
        Row { if(product!=null) TextButton(onClick={onDelete(product)}) { Text("Eliminar",color=Color(0xFF9B4336)) }; TextButton(onClick=onDismiss) { Text("Cancelar",color=Muted) } }
    })
}

@Composable
private fun FormField(label:String,value:String,onChange:(String)->Unit,numeric:Boolean=false) {
    OutlinedTextField(value,onChange,Modifier.fillMaxWidth(),label={Text(label)},singleLine=true,shape=RoundedCornerShape(12.dp),keyboardOptions=if(numeric) KeyboardOptions(keyboardType=KeyboardType.Decimal) else KeyboardOptions.Default,colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Coffee,unfocusedBorderColor=Latte))
}
