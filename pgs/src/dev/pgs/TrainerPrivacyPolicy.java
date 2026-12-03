package dev.pgs;

import java.util.Properties;
import java.util.Random;

/** Presentation only. Never accepts a game account ID or changes a real account label. */
final class TrainerPrivacyPolicy {
    static final int ORIGINAL=0,MASK=1,ALIAS=2;
    static final String DEFAULT_ALIAS="noneofyourbusiness";
    static final int MAX_ALIAS=24;
    static final class State {
        final int mode;final String alias;final boolean game,phrases;
        State(int mode,String alias,boolean game,boolean phrases){
            if(mode<ORIGINAL||mode>ALIAS||!validAlias(alias))throw new IllegalArgumentException("Invalid privacy settings");
            this.mode=mode;this.alias=alias;this.game=game&&mode!=ORIGINAL;this.phrases=phrases;
        }
        boolean privateMode(){return mode!=ORIGINAL;}
        String display(String original,int ordinal){
            if(mode==ORIGINAL)return original==null?"":original;
            // No substitute name in hidden mode. A chooser may retain only its anonymous row number
            // so the user can distinguish accounts before switching or deleting a saved profile.
            if(mode==MASK)return ordinal>0?Integer.toString(ordinal):"";
            return alias+(ordinal>0?" · "+ordinal:"");
        }
        String config(boolean verified){
            // 3 holds prior masks, without modifying or restoring text, during an unknown identity.
            int effective=!game||mode==ORIGINAL?0:verified?mode:3;
            return "P1|"+effective+"|"+(phrases?1:0)+"|"+alias;
        }
        Properties properties(){
            Properties p=new Properties();p.setProperty("version","1");p.setProperty("mode",Integer.toString(mode));
            p.setProperty("alias",alias);p.setProperty("game",Boolean.toString(game));p.setProperty("phrases",Boolean.toString(phrases));return p;
        }
    }
    static State defaults(){return new State(ORIGINAL,DEFAULT_ALIAS,false,false);}
    // A damaged existing file masks local labels conservatively and leaves experimental Unity off.
    static State recover(){return new State(MASK,DEFAULT_ALIAS,false,false);}
    static State read(Properties p){
        if(!"1".equals(p.getProperty("version"))||!p.getProperty("mode","").matches("[012]")||
            !p.getProperty("game","").matches("true|false")||!p.getProperty("phrases","").matches("true|false"))return recover();
        try{return new State(Integer.parseInt(p.getProperty("mode")),p.getProperty("alias"),Boolean.parseBoolean(p.getProperty("game")),Boolean.parseBoolean(p.getProperty("phrases")));}
        catch(IllegalArgumentException bad){return recover();}
    }
    static boolean validAlias(String value){
        if(value==null||value.length()<1||value.length()>MAX_ALIAS||!value.equals(value.trim())||value.contains("  "))return false;
        boolean word=false;
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);boolean alnum=c>='A'&&c<='Z'||c>='a'&&c<='z'||c>='0'&&c<='9';
            if(alnum)word=true;
            else if(c!=' '&&c!='_'&&c!='-'&&c!='.')return false;
        }
        return word;
    }
    static String generate(Random random){
        if(random==null)throw new IllegalArgumentException("Missing random");
        return "PGS_Treinador"+Integer.toString(10000+random.nextInt(10000)).substring(1);
    }
    private TrainerPrivacyPolicy(){}
}
