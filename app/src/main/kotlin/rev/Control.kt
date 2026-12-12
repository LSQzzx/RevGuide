package rev

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

class Control(val desk:Desk) {
    val ui=desk.ui
    val steps=mutableStateListOf<Step>()
    var goal by mutableStateOf("")
    var input by mutableStateOf("")
    var running by mutableStateOf(false)
    var engine=Agent()
    var state by mutableStateOf("ready")
    var profile by mutableStateOf(Profile.from(ui.prefs))
    fun reset(){
        steps.clear();goal="";input="";state="ready"
    }
    fun start(single:Boolean=false){
        if(desk.busy || running || desk.current==null)return
        if(profile["model"].isBlank()){ui.goto("settings");return}
        if(input.isNotBlank()){
            if(state in listOf("finish","stopped"))goal=""
            goal=(goal+"\n"+input).trim()
            input=""
        }
        if(goal.isBlank())return
        engine=Agent()
        desk.work {
            running=true
            try{
                profile.validate()
                OpenModel(profile,Keys.access(profile),ui.aiZh).use{ run(it,single) }
            }finally{
                running=false
                if(state=="working")state=if(engine.stopped)"stopped" else "paused"
            }
        }
    }
    fun context():String {
        val recent=steps.takeLast(12).mapIndexed{i,s->
            "#${steps.size-minOf(12,steps.size)+i+1} ${s.d.op} ${s.d.at} ${s.d.assessment}\n${s.result.take(2500)}"
        }.joinToString("\n")
        return "Goal: $goal\n${desk.info}\nCursor: ${ui.location}\nValid evidence IDs: ${if(steps.isEmpty())"none, use []" else "1..${steps.size}"}\nResults:\n"+recent.takeLast(profile.context-profile.output-1024)
    }
    suspend fun run(model:Model,single:Boolean=false) {
        state="working"
        var revision=desk.bridge.p.modificationNumber
        engine.run(model,{revision=desk.bridge.p.modificationNumber;context()},single){raw->
            val refs=(raw.args["evidence"] as? JsonArray).orEmpty().map{it.jsonPrimitive.int}
            val valid=refs.filter{it in 1..steps.size}
            val d=raw.copy(args=JsonObject(raw.args+("evidence" to JsonArray(valid.map(::JsonPrimitive)))))
            if(d.op in writes)require(valid.isNotEmpty() && valid.size==refs.size){"Unknown evidence"}
            val result=try {
                if(d.at.isNotBlank()) {desk.bridge.focus(d.at)}
                when(d.op){
                    in writes->desk.bridge.write(d,revision).also{desk.saveProgram()}
                    "finish"->d.assessment
                    "navigate"->desk.bridge.read("listing",d.at)
                    "recall"->steps.filter{it.result.contains(d.query,true)||it.d.at==d.query}.takeLast(4).joinToString("\n"){it.result.take(1600)}
                    else->desk.bridge.read(d.op,d.at,d.query,d.offset)
                }
            } catch(e:Exception){"Error: "+e.message}
            val cost=(d.input*(profile["costIn"].toDoubleOrNull()?:0.0)+d.output*(profile["costOut"].toDoubleOrNull()?:0.0))/1e6
            steps.add(Step(d,result,cost=cost))
            if(d.op in writes && result.startsWith("Error:")){
                engine.paused=true
                ui.status=result
            }
            if(d.op=="finish")state="finish"
            result
        }
    }
}

@Composable fun Shell.providerSettings(){
    val ctrl=desk.ctrl
    var current by remember{mutableStateOf(ctrl.profile)}
    val values=remember(current){current.fields.toList().toMutableStateMap()}
    var key by remember(current){mutableStateOf("")}
    Text(t("providerHelp"),color=muted,fontSize=13.sp)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        val profiles=prefs.getProperty("profiles","default").split(",")
        profiles.forEach { id->
            val p=Profile.from(prefs,id)
            TextButton({current=p;ctrl.profile=p;prefs["selected"]=id;save()}){Text((if(current.id==id)"● " else "")+p["provider"])}
        }
        TextButton({current=Profile(uid(),Profile.defaults)}){Text("＋ "+t("new"))}
    }
    Profile.defaults.keys.toList().chunked(2).forEach { row->
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
            row.forEach{k->OutlinedTextField(values[k].orEmpty(),{values[k]=it},Modifier.weight(1f),label={Text(t(k))},singleLine=true)}
        }
    }
    OutlinedTextField(key,{key=it},Modifier.fillMaxWidth(),label={Text(t("key"))},singleLine=true,visualTransformation=PasswordVisualTransformation())
    Row{
        Button({desk.work{
            val p=Profile(current.id,values.toMap())
            p.validate()
            if(key.isNotEmpty()) Keys.access(p,key)
            key=""
            p.fields.forEach{(k,v)->prefs["profile.${p.id}.$k"]=v}
            prefs["profiles"]=(prefs.getProperty("profiles","default").split(",")+p.id).distinct().joinToString(",")
            prefs["selected"]=p.id
            ctrl.profile=p;current=p;save();status="✓ "+t("save")
        }}){Text(t("save"))}
        TextButton({desk.work{
            val p=Profile(current.id,values.toMap());p.validate()
            status=t("working")
            OpenModel(p,key.ifEmpty{Keys.access(p)},aiZh).use{it.decide("Connection test. Call finish immediately.")}
            status="✓ "+t("test")
        }}){Text(t("test"))}
        TextButton({desk.work{Keys.access(current,"");status="✓ "+t("forget")}}){Text(t("forget"))}
    }
}

@Composable fun Shell.controls(){
    val ctrl=desk.ctrl
    val steps=ctrl.steps
    Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text(t("agent"),fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
        Text("● "+t(ctrl.state)+"    "+ctrl.profile["model"],color=if(ctrl.running)green else accent,fontSize=13.sp)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            if(status.isNotEmpty())Text(status,color=gold,fontSize=13.sp)
            if(sample.isBlank())card(t("ready"),t("open"))
            else if(steps.isEmpty())card(t("goal"),t("providerHelp"))
            steps.takeLast(4).forEachIndexed{i,s->
                Text("✓  "+s.d.op+"  "+s.d.at,Modifier.clickable{if(s.d.at.isNotBlank())desk.work{desk.bridge.focus(s.d.at);Host.edt{goto("browser")}}},
                    color=if(i==minOf(4,steps.size)-1)gold else green,fontSize=14.sp)
            }
            steps.lastOrNull()?.let { s->
                val d=s.d
                if(d.objective.isNotBlank())card(t("goal"),d.objective)
                if(d.observation.isNotBlank())card(t("observation"),d.observation)
                if(d.assessment.isNotBlank())card(t("decision"),d.assessment)
                if(d.next.isNotBlank())card(t("next"),d.next)
                card(d.op,s.result.take(1800))
            }
        }
        OutlinedTextField(ctrl.input,{ctrl.input=it},Modifier.fillMaxWidth(),placeholder={Text(t("direct"))},maxLines=4)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            if(ctrl.running){
                TextButton({ctrl.engine.paused=true}){Text(t("pause"))}
                TextButton({ctrl.engine.stopped=true}){Text(t("stop"))}
            }else{
                Button({ctrl.start()},enabled=!desk.busy && sample.isNotEmpty()){Text(t("run"))}
                TextButton({ctrl.start(true)},enabled=!desk.busy && sample.isNotEmpty()){Text(t("step"))}
            }
            TextButton({goto("settings")}){Text(t("settings"))}
        }
    }
}
