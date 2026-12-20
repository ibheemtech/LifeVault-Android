package com.lifevault
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Composable fun FinanceScreen(onBack:()->Unit){
 val context=LocalContext.current;val scope=rememberCoroutineScope()
 var entries by remember{mutableStateOf<List<FinanceEntry>>(emptyList())};var query by remember{mutableStateOf("")}
 var dialog by remember{mutableStateOf(false)};var editing by remember{mutableStateOf<FinanceEntry?>(null)}
 var type by remember{mutableStateOf("EXPENSE")};var amount by remember{mutableStateOf("")};var category by remember{mutableStateOf("")};var note by remember{mutableStateOf("")}
 var dateText by remember{mutableStateOf(SimpleDateFormat("yyyy-MM-dd",Locale.US).format(Date()))}
 var status by remember{mutableStateOf("Transactions are encrypted and stored on this device.")};var busy by remember{mutableStateOf(false)}
 val currency=remember{NumberFormat.getCurrencyInstance(Locale("en","NG"))}
 fun refresh(){scope.launch{busy=true;runCatching{EncryptedFinanceStore.list(context)}.onSuccess{entries=it}.onFailure{status=it.message?:"Could not load transactions."};busy=false}}
 LaunchedEffect(Unit){refresh()}
 val month=entries.filter{val d=Date(it.dateMillis);val f=SimpleDateFormat("yyyy-MM",Locale.US);f.format(d)==f.format(Date())}
 val income=month.filter{it.type=="INCOME"}.sumOf{it.amountKobo};val expense=month.filter{it.type=="EXPENSE"}.sumOf{it.amountKobo}
 val visible=entries.filter{it.category.contains(query,true)||it.note.contains(query,true)||it.type.contains(query,true)}
 Column(Modifier.fillMaxSize().background(Color(0xFF090D18)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Row(verticalAlignment=Alignment.CenterVertically){IconButton(onClick=onBack){Icon(Icons.Rounded.ArrowBack,"Back",tint=Color.White)}
   Column(Modifier.weight(1f)){Text("Finance",color=Color.White,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text("Private income and expense tracker",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall)}
   IconButton(onClick={editing=null;type="EXPENSE";amount="";category="";note="";dateText=SimpleDateFormat("yyyy-MM-dd",Locale.US).format(Date());dialog=true}){Icon(Icons.Rounded.Add,"Add transaction",tint=Color(0xFFB9C7FF))}
  }
  Card(shape=RoundedCornerShape(20.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
   Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
    Text("THIS MONTH",color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelMedium)
    Text("Balance  "+currency.format((income-expense)/100.0),color=Color.White,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
     Column{Text("Income",color=Color(0xFF8DE0B0));Text(currency.format(income/100.0),color=Color.White)}
     Column(horizontalAlignment=Alignment.End){Text("Expenses",color=Color(0xFFFFA0A0));Text(currency.format(expense/100.0),color=Color.White)}
    }
   }
  }
  OutlinedTextField(value=query,onValueChange={query=it},modifier=Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Search transactions")},leadingIcon={Icon(Icons.Rounded.Search,null)})
  if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
  if(visible.isEmpty())Text("No transactions yet. Tap + to record income or an expense.",color=Color(0xFFA6B2C8))
  else LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
   items(visible,key={it.id}){item->Card(shape=RoundedCornerShape(15.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF151D2E))){
    Row(Modifier.fillMaxWidth().clickable{
     editing=item;type=item.type;amount=BigDecimal.valueOf(item.amountKobo,2).toPlainString();category=item.category;note=item.note
     dateText=SimpleDateFormat("yyyy-MM-dd",Locale.US).format(Date(item.dateMillis));dialog=true
    }.padding(12.dp),verticalAlignment=Alignment.CenterVertically){
     Column(Modifier.weight(1f)){Text(item.category,color=Color.White,fontWeight=FontWeight.SemiBold);Text(item.type+" • "+SimpleDateFormat("dd MMM yyyy",Locale.US).format(Date(item.dateMillis)),color=Color(0xFFA6B2C8),style=MaterialTheme.typography.labelSmall);if(item.note.isNotBlank())Text(item.note,color=Color(0xFFA6B2C8),maxLines=1)}
     Text((if(item.type=="INCOME")"+" else "−")+currency.format(item.amountKobo/100.0),color=if(item.type=="INCOME")Color(0xFF8DE0B0) else Color(0xFFFFA0A0),fontWeight=FontWeight.Bold)
     IconButton(onClick={scope.launch{runCatching{EncryptedFinanceStore.delete(context,item.id)}.onSuccess{status="Transaction deleted.";refresh()}.onFailure{status=it.message?:"Delete failed."}}}){Icon(Icons.Rounded.DeleteOutline,"Delete",tint=Color(0xFFFF9B9B))}
    }
   }}
  }
  Text(status,color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
  Text("AES-GCM encrypted local storage. No bank connection or cloud sync is enabled.",color=Color(0xFF8996AE),style=MaterialTheme.typography.labelSmall)
 }
 if(dialog)AlertDialog(onDismissRequest={dialog=false},title={Text(if(editing==null)"Add transaction" else "Edit transaction")},text={
  Column(verticalArrangement=Arrangement.spacedBy(7.dp)){
   Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(selected=type=="EXPENSE",onClick={type="EXPENSE"},label={Text("Expense")});FilterChip(selected=type=="INCOME",onClick={type="INCOME"},label={Text("Income")})}
   OutlinedTextField(value=amount,onValueChange={amount=it.filter{c->c.isDigit()||c=='.'}.take(15)},label={Text("Amount (NGN)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true)
   OutlinedTextField(value=category,onValueChange={category=it.take(80)},label={Text("Category")},singleLine=true)
   OutlinedTextField(value=dateText,onValueChange={dateText=it.take(10)},label={Text("Date YYYY-MM-DD")},singleLine=true)
   OutlinedTextField(value=note,onValueChange={note=it.take(2000)},label={Text("Note (optional)")},minLines=2)
  }
 },confirmButton={TextButton(onClick={scope.launch{
  runCatching{
   val kobo=BigDecimal(amount.trim()).movePointRight(2).setScale(0,RoundingMode.UNNECESSARY).longValueExact()
   val date=SimpleDateFormat("yyyy-MM-dd",Locale.US).apply{isLenient=false}.parse(dateText)?:error("Enter a valid date.")
   EncryptedFinanceStore.save(context,editing?.id,type,kobo,category,note,date.time)
  }.onSuccess{status="Transaction securely saved.";dialog=false;refresh()}.onFailure{status=it.message?:"Could not save transaction."}
 }}){Text("Save")}},dismissButton={TextButton(onClick={dialog=false}){Text("Cancel")}})
}