#include <jni.h>
#include "native_artwork_policy.h"
#include <cstring>

// No Unity calls from Java. Only bounded data copies under the mailbox's lock.
namespace {
jboolean JNICALL start(JNIEnv*,jclass,jlong epoch){
    if(epoch<=0)return JNI_FALSE;
    try{return pgs_artwork::start(uint64_t(epoch))?JNI_TRUE:JNI_FALSE;}catch(...){return JNI_FALSE;}
}
jboolean JNICALL submit(JNIEnv *env,jclass,jlong epoch,jint kind,jint id,jint flags,jstring name){
    if(epoch<=0||!name||env->GetStringLength(name)>96||env->ExceptionCheck())return JNI_FALSE;
    const char *p=env->GetStringUTFChars(name,nullptr);if(!p)return JNI_FALSE;
    bool accepted=false;
    try{pgs_artwork::Key k{kind,id,flags,p};accepted=pgs_artwork::submit(uint64_t(epoch),k);}catch(...){}
    env->ReleaseStringUTFChars(name,p);
    return accepted?JNI_TRUE:JNI_FALSE;
}
jbyteArray JNICALL poll(JNIEnv *env,jclass,jlong epoch){
    if(epoch<=0)return nullptr;
    try{
        std::vector<uint8_t> bytes;
        if(!pgs_artwork::take(uint64_t(epoch),bytes)||bytes.size()<pgs_artwork::kHeader||bytes.size()>pgs_artwork::kFrameMax)return nullptr;
        auto out=env->NewByteArray(jsize(bytes.size()));if(!out)return nullptr;
        env->SetByteArrayRegion(out,0,jsize(bytes.size()),reinterpret_cast<const jbyte*>(bytes.data()));
        return out;
    }catch(...){return nullptr;}
}
void JNICALL reset(JNIEnv*,jclass,jlong epoch){if(epoch>0)try{pgs_artwork::reset(uint64_t(epoch));}catch(...){}}
jboolean JNICALL handoff(JNIEnv*,jclass,jlong epoch,jboolean wanted,jint width,jint height,jfloat left,jfloat top,jfloat right,jfloat bottom,jboolean pulse){
    if(epoch<=0)return JNI_FALSE;
    try{return pgs_artwork::explorer_handoff(uint64_t(epoch),wanted==JNI_TRUE,width,height,left,top,right,bottom,pulse==JNI_TRUE)?JNI_TRUE:JNI_FALSE;}catch(...){return JNI_FALSE;}
}
jboolean JNICALL outcome(JNIEnv *env,jclass,jlong epoch,jlong serial,jlong sampled,jstring message,jint kind,jboolean success){
    if(epoch<=0||serial<=0||sampled<=0||!message||env->ExceptionCheck())return JNI_FALSE;
    auto n=env->GetStringLength(message);
    if(n<1||n>120||env->ExceptionCheck())return JNI_FALSE;
    jchar chars[120];env->GetStringRegion(message,0,n,chars);
    if(env->ExceptionCheck())return JNI_FALSE;
    try{return pgs_artwork::explorer_outcome(uint64_t(epoch),uint64_t(serial),uint64_t(sampled),
         std::vector<uint16_t>(chars,chars+n),kind,success==JNI_TRUE)?JNI_TRUE:JNI_FALSE;}catch(...){return JNI_FALSE;}
}
const JNINativeMethod methods[]={
    {const_cast<char*>("nativeArtworkStart"),const_cast<char*>("(J)Z"),reinterpret_cast<void*>(start)},
    {const_cast<char*>("nativeArtworkSubmit"),const_cast<char*>("(JIIILjava/lang/String;)Z"),reinterpret_cast<void*>(submit)},
    {const_cast<char*>("nativeArtworkPoll"),const_cast<char*>("(J)[B"),reinterpret_cast<void*>(poll)},
    {const_cast<char*>("nativeArtworkReset"),const_cast<char*>("(J)V"),reinterpret_cast<void*>(reset)},
    {const_cast<char*>("nativeExplorerHandoff"),const_cast<char*>("(JZIIFFFFZ)Z"),reinterpret_cast<void*>(handoff)},
    {const_cast<char*>("nativeExplorerOutcome"),const_cast<char*>("(JJJLjava/lang/String;IZ)Z"),reinterpret_cast<void*>(outcome)}
};
}
int pgs_register_native_artwork(JNIEnv *env){
    if(!env)return -1;
    jclass c=env->FindClass("dev/pgs/PgsAssetManager");
    if(!c){if(env->ExceptionCheck())env->ExceptionClear();return -1;}
    auto rc=env->RegisterNatives(c,methods,sizeof(methods)/sizeof(methods[0]));
    env->DeleteLocalRef(c);
    if(env->ExceptionCheck())env->ExceptionClear();
    return rc==JNI_OK?0:-1;
}
