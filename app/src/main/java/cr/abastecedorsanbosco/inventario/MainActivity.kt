package cr.abastecedorsanbosco.inventario

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private val Cream = Color(0xFFF4F1E9)
private val Paper = Color(0xFFFFFEFB)
private val Navy = Color(0xFF142D4E)
private val NavyLight = Color(0xFF294B70)
private val Sand = Color(0xFFD8C6A5)
private val Ink = Color(0xFF202B38)
private val Muted = Color(0xFF788391)

data class Product(val id: Long = 0, val barcode: String, val name: String, val brand: String, val quantity: Int, val price: Double)

class InventoryDb(context: android.content.Context) : SQLiteOpenHelper(context, "san_bosco.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE products(id INTEGER PRIMARY KEY AUTOINCREMENT, barcode TEXT, name TEXT NOT NULL, brand TEXT, quantity INTEGER NOT NULL, price REAL NOT NULL)")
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
        if (p.id == 0L) writableDatabase.insert("products", null, v)
        else writableDatabase.update("products", v, "id=?", arrayOf(p.id.toString()))
    }
    fun delete(id: Long) { writableDatabase.delete("products", "id=?", arrayOf(id.toString())) }
    fun replace(items: List<Product>) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete("products", null, null)
            items.forEach { p -> val v=ContentValues().apply { put("barcode",p.barcode); put("name",p.name); put("brand",p.brand); put("quantity",p.quantity); put("price",p.price) }; writableDatabase.insert("products",null,v) }
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
    }
}

class MainActivity : ComponentActivity() {
    private lateinit var db: InventoryDb
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = InventoryDb(this)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary=Navy, secondary=Sand, tertiary=NavyLight, background=Cream,
                surface=Paper, onPrimary=Color.White, onSurface=Ink
            )) { InventoryScreen(db) }
        }
    }
}

@Composable
private fun InventoryScreen(db: InventoryDb) {
    var products by remember { mutableStateOf(db.all()) }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Product?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }
    var scanForForm by remember { mutableStateOf(false) }
    var scannedBarcode by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    val context = LocalContext.current

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching {
            val arr = JSONArray()
            products.forEach { p -> arr.put(JSONObject().put("barcode",p.barcode).put("name",p.name).put("brand",p.brand).put("quantity",p.quantity).put("price",p.price)) }
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(arr.toString(2)) } ?: error("No se pudo escribir el archivo")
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
            db.replace(restored); products = db.all()
            message = "Se importaron ${restored.size} productos correctamente."
        }.onFailure { message = "Archivo inválido o incompatible: ${it.localizedMessage}" }
    }

    val filtered = products.filter { it.name.contains(query,true) || it.brand.contains(query,true) || it.barcode.contains(query) }
    Column(Modifier.fillMaxSize().background(Cream).padding(18.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ABASTECEDOR", color=NavyLight, style=MaterialTheme.typography.labelLarge, fontWeight=FontWeight.Bold)
                Text("San Bosco", color=Navy, style=MaterialTheme.typography.headlineMedium, fontWeight=FontWeight.ExtraBold)
                Text("Control de inventario", color=Muted, style=MaterialTheme.typography.bodyMedium)
            }
            Box(Modifier.size(56.dp).background(Navy, RoundedCornerShape(18.dp)), contentAlignment=Alignment.Center) {
                Text("🛒", style=MaterialTheme.typography.headlineMedium)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            StatCard("Productos", products.size.toString(), Modifier.weight(1f))
            StatCard("Unidades", products.sumOf { it.quantity }.toString(), Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(query, { query=it }, Modifier.fillMaxWidth(), placeholder={Text("Buscar por nombre, marca o código")}, singleLine=true, shape=RoundedCornerShape(16.dp), colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Navy, unfocusedBorderColor=Sand))
        Spacer(Modifier.height(10.dp))
        Button(onClick={scanForForm=false;showScanner=true}, Modifier.fillMaxWidth().height(48.dp), shape=RoundedCornerShape(14.dp), colors=ButtonDefaults.buttonColors(containerColor=NavyLight)) {
            Text("▦  Escanear QR o código de barras", fontWeight=FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick={editing=null;scannedBarcode=null;showForm=true}, Modifier.fillMaxWidth().height(50.dp), shape=RoundedCornerShape(15.dp), colors=ButtonDefaults.buttonColors(containerColor=Navy)) {
            Text("+  Agregar producto", fontWeight=FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick={export.launch("inventario-san-bosco.json")}, Modifier.weight(1f), colors=ButtonDefaults.outlinedButtonColors(contentColor=Navy)) { Text("Exportar") }
            OutlinedButton(onClick={import.launch(arrayOf("application/json","text/json"))}, Modifier.weight(1f), colors=ButtonDefaults.outlinedButtonColors(contentColor=Navy)) { Text("Importar") }
        }
        if (message.isNotBlank()) Text(message, color=Muted, style=MaterialTheme.typography.bodySmall, modifier=Modifier.padding(vertical=6.dp))
        Spacer(Modifier.height(8.dp))
        Text("Inventario", color=Navy, style=MaterialTheme.typography.titleLarge, fontWeight=FontWeight.Bold)
        if (filtered.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment=Alignment.Center) {
            Text(if(products.isEmpty()) "Aún no hay productos. Agrega el primero." else "No se encontraron productos.", color=Muted)
        } else LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp), contentPadding=PaddingValues(vertical=8.dp)) {
            items(filtered, key={it.id}) { p ->
                Card(Modifier.fillMaxWidth().clickable { editing=p;scannedBarcode=null;showForm=true }, colors=CardDefaults.cardColors(containerColor=Paper), shape=RoundedCornerShape(16.dp), elevation=CardDefaults.cardElevation(1.dp)) {
                    Row(Modifier.padding(14.dp), verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, color=Ink, fontWeight=FontWeight.Bold)
                            Text(listOf(p.brand,p.barcode).filter{it.isNotBlank()}.joinToString(" · "), color=Muted, style=MaterialTheme.typography.bodySmall)
                            Text("Cantidad: ${p.quantity}", color=NavyLight, style=MaterialTheme.typography.bodySmall)
                        }
                        Text("₡${"%,.0f".format(p.price)}", color=Navy, fontWeight=FontWeight.ExtraBold)
                    }
                }
            }
        }
    }

    if(showForm) ProductDialog(editing, scannedBarcode, onDismiss={showForm=false;scannedBarcode=null}, onScan={scanForForm=true;showScanner=true}, onSave={ p -> db.save(p);products=db.all();showForm=false;scannedBarcode=null }, onDelete={ p -> db.delete(p.id);products=db.all();showForm=false })
    if(showScanner) BarcodeScannerDialog(
        onDismiss={showScanner=false},
        onDetected={ code ->
            showScanner=false
            if(scanForForm) scannedBarcode=code
            else {
                val found=products.firstOrNull { it.barcode.equals(code,true) }
                if(found!=null) { editing=found;scannedBarcode=null;showForm=true;message="Producto encontrado: ${found.name}" }
                else { editing=null;scannedBarcode=code;showForm=true;message="Código leído. Completa los datos del nuevo producto." }
            }
        }
    )
}

@Composable
private fun BarcodeScannerDialog(onDismiss:()->Unit, onDetected:(String)->Unit) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    var permissionGranted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var permissionDenied by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionGranted=granted
        permissionDenied=!granted
    }
    LaunchedEffect(Unit) { if(!permissionGranted) permissionLauncher.launch(Manifest.permission.CAMERA) }

    Dialog(onDismissRequest=onDismiss, properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Card(Modifier.fillMaxWidth().fillMaxHeight(0.82f).padding(16.dp), shape=RoundedCornerShape(22.dp), colors=CardDefaults.cardColors(containerColor=Paper)) {
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Text("Escáner de productos", color=Navy, style=MaterialTheme.typography.titleLarge, fontWeight=FontWeight.Bold)
                Text("Centra el código QR o de barras dentro de la cámara.", color=Muted, style=MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                when {
                    permissionGranted && activity != null -> CameraScannerPreview(Modifier.weight(1f).fillMaxWidth(), activity, onDetected)
                    permissionDenied -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment=Alignment.Center) { Text("Se necesita permiso de cámara para escanear. Actívalo en los ajustes de Android.", color=Ink) }
                    else -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment=Alignment.Center) { CircularProgressIndicator(color=Navy) }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick=onDismiss, Modifier.fillMaxWidth(), colors=ButtonDefaults.outlinedButtonColors(contentColor=Navy)) { Text("Cerrar escáner") }
            }
        }
    }
}

@Composable
private fun CameraScannerPreview(modifier:Modifier, activity:ComponentActivity, onDetected:(String)->Unit) {
    val context= LocalContext.current
    val executor= remember { Executors.newSingleThreadExecutor() }
    val delivered= remember { AtomicBoolean(false) }
    val options= remember {
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_QR_CODE, Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39, Barcode.FORMAT_ITF, Barcode.FORMAT_CODABAR,
                Barcode.FORMAT_DATA_MATRIX, Barcode.FORMAT_PDF417, Barcode.FORMAT_AZTEC
            ).build()
    }
    val scanner= remember { BarcodeScanning.getClient(options) }
    AndroidView(modifier=modifier, factory={ ctx ->
        val previewView=PreviewView(ctx).apply { scaleType=PreviewView.ScaleType.FILL_CENTER }
        val cameraProviderFuture=ProcessCameraProvider.getInstance(ctx)
        cameraProviderFuture.addListener({
            val provider=cameraProviderFuture.get()
            val preview=Preview.Builder().build().also { it.surfaceProvider=previewView.surfaceProvider }
            val analysis=ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analysis.setAnalyzer(executor) { imageProxy ->
                val mediaImage=imageProxy.image
                if(mediaImage==null || delivered.get()) { imageProxy.close() }
                else {
                    val image=InputImage.fromMediaImage(mediaImage,imageProxy.imageInfo.rotationDegrees)
                    scanner.process(image)
                        .addOnSuccessListener { barcodes ->
                            val value=barcodes.firstNotNullOfOrNull { it.rawValue?.takeIf(String::isNotBlank) }
                            if(value!=null && delivered.compareAndSet(false,true)) activity.runOnUiThread { onDetected(value) }
                        }
                        .addOnCompleteListener { imageProxy.close() }
                }
            }
            try {
                provider.unbindAll()
                provider.bindToLifecycle(activity,CameraSelector.DEFAULT_BACK_CAMERA,preview,analysis)
            } catch (_: Exception) { }
        },ContextCompat.getMainExecutor(ctx))
        previewView
    })
    DisposableEffect(Unit) {
        onDispose { runCatching { scanner.close() }; executor.shutdown() }
    }
}

@Composable
private fun StatCard(label:String,value:String,modifier:Modifier=Modifier) {
    Card(modifier, colors=CardDefaults.cardColors(containerColor=Paper), shape=RoundedCornerShape(15.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(label,color=Muted,style=MaterialTheme.typography.bodySmall)
            Text(value,color=Navy,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
        }
    }
}

@Composable
private fun ProductDialog(product:Product?, scannedBarcode:String?, onDismiss:()->Unit, onScan:()->Unit, onSave:(Product)->Unit, onDelete:(Product)->Unit) {
    var barcode by remember(product?.id) { mutableStateOf(product?.barcode ?: "") }
    var name by remember(product?.id) { mutableStateOf(product?.name ?: "") }
    var brand by remember(product?.id) { mutableStateOf(product?.brand ?: "") }
    var quantity by remember(product?.id) { mutableStateOf(product?.quantity?.toString() ?: "1") }
    var price by remember(product?.id) { mutableStateOf(product?.price?.toString() ?: "") }
    LaunchedEffect(scannedBarcode) { if(!scannedBarcode.isNullOrBlank()) barcode=scannedBarcode }
    AlertDialog(onDismissRequest=onDismiss, containerColor=Paper,
        title={Text(if(product==null) "Nuevo producto" else "Editar producto",color=Navy,fontWeight=FontWeight.Bold)},
        text={
            Column(verticalArrangement=Arrangement.spacedBy(7.dp)) {
                OutlinedTextField(barcode,{barcode=it},Modifier.fillMaxWidth(),label={Text("Código QR / barras")},singleLine=true,shape=RoundedCornerShape(12.dp),colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Navy,unfocusedBorderColor=Sand),trailingIcon={TextButton(onClick=onScan){Text("Escanear",color=Navy)}})
                FormField("Nombre del producto",name,{name=it})
                FormField("Marca",brand,{brand=it})
                FormField("Cantidad",quantity,{quantity=it},true)
                FormField("Precio (₡)",price,{price=it},true)
            }
        },
        confirmButton={ TextButton(onClick={ if(name.isNotBlank() && (quantity.toIntOrNull() ?: 0)>=0 && (price.toDoubleOrNull() ?: -1.0)>=0) onSave(Product(product?.id ?: 0,barcode.trim(),name.trim(),brand.trim(),quantity.toInt(),price.toDouble())) }) { Text("Guardar",color=Navy,fontWeight=FontWeight.Bold) } },
        dismissButton={ Row { if(product!=null) TextButton(onClick={onDelete(product)}) { Text("Eliminar",color=Color(0xFF9B4336)) }; TextButton(onClick=onDismiss) { Text("Cancelar",color=Muted) } } }
    )
}

@Composable
private fun FormField(label:String,value:String,onChange:(String)->Unit,numeric:Boolean=false) {
    OutlinedTextField(value,onChange,Modifier.fillMaxWidth(),label={Text(label)},singleLine=true,shape=RoundedCornerShape(12.dp),keyboardOptions=if(numeric) KeyboardOptions(keyboardType=KeyboardType.Decimal) else KeyboardOptions.Default,colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Navy,unfocusedBorderColor=Sand))
}
