package dev.pgs;

/** Semantic cartography, shared by the Android painter and the host visual review.
 * Game-inspired day/night palette: aqua urban blocks, grass, blue water and warm road edges.
 * This is an original OpenMapTiles style, not copied Google tiles. */
final class MapVectorStyle {
    static final int PASS_COUNT=15;
    private MapVectorStyle(){}
    static int theme(boolean dark,int light,int night){return dark?night:light;}
    static int background(boolean dark){return theme(dark,0xff8ecbb0,0xff344c78);}
    static int loading(boolean dark){return theme(dark,0xffe8edef,0xff1b252b);}
    static int label(boolean dark){return theme(dark,0xff254f61,0xffe5ecff);}
    static int halo(boolean dark){return theme(dark,0xffe6f7e8,0xff253c65);}
    static int order(MapVectorData.Feature f,int zoom){
        if(f.type==3){
            switch(f.layer){
                case "landuse":return 0;case "landcover":return 1;case "park":return 2;
                case "water":return 3;case "building":return zoom>=15?4:-1;
                default:return -1;
            }
        }
        if(f.type!=2)return -1;
        if(f.layer.equals("waterway"))return 5;
        if(f.layer.equals("boundary"))return zoom<=12?6:-1;
        if(!f.layer.equals("transportation"))return -1;
        switch(f.kind){
            case "rail":case "transit":return zoom>=10?7:-1;
            case "path":case "track":return zoom>=13?8:-1;
            case "motorway":case "trunk":return 13;
            case "primary":case "secondary":return 11;
            case "tertiary":return zoom>=9?9:-1;
            case "minor":case "service":case "residential":case "unclassified":
                return zoom>=11?9:-1;
            default:return -1;
        }
    }
    static boolean road(int order){return order==9||order==11||order==13;}
    static boolean paintInPass(int order,int pass){return order>=0&&(order==pass||(road(order)&&pass==order+1));}
    static int ink(MapVectorData.Feature f,int order,int pass,boolean dark){
        if(order==0){
            switch(f.kind){
                case "cemetery":case "recreation_ground":case "allotments":return theme(dark,0xff85c367,0xff254943);
                case "commercial":case "industrial":case "retail":return theme(dark,0xff79b5b4,0xff3e5883);
                case "hospital":case "school":case "university":return theme(dark,0xff90c7bd,0xff4a628b);
                default:return theme(dark,0xff7dbfba,0xff3d5680);
            }
        }
        if(order==1){
            switch(f.kind){
                case "wood":return theme(dark,0xff69ac51,0xff244b47);
                case "grass":return theme(dark,0xff86c65a,0xff2e5751);
                case "sand":return theme(dark,0xffeadca2,0xff666c7e);
                case "ice":return theme(dark,0xffd1f0f0,0xff536f9a);
                case "rock":return theme(dark,0xff9ebcb0,0xff475b7f);
                default:return theme(dark,0xff9bd08a,0xff345b56);
            }
        }
        if(order==2)return theme(dark,0xff75b94d,0xff234e42);
        if(order==3||order==5)return theme(dark,0xff268fda,0xff172b64);
        if(order==4)return theme(dark,0xffa9dbd4,0xff6a84ac);
        if(order==6)return theme(dark,0xff9dc6bf,0xff657da3);
        if(order==7)return theme(dark,0xff789b9f,0xff6982a4);
        if(order==8)return theme(dark,0xffe1dca0,0xff82769b);
        // Blue-gray street surfaces with warm edges by day, indigo with muted rose by night.
        if(order==9)return pass==order?theme(dark,0xffeddda3,0xffa38091):theme(dark,0xff7495a0,0xff304d88);
        if(order==11)return pass==order?theme(dark,0xfff5e1a1,0xffb18a9b):theme(dark,0xff638895,0xff294783);
        return pass==order?theme(dark,0xfff8e4a2,0xffbc94a4):theme(dark,0xff557f8f,0xff233f82);
    }
    static float width(int order,int pass,int zoom){
        if(order<=4)return 0;
        if(order==5)return Math.max(.9f,Math.min(5,(zoom-7)*.45f));
        if(order==6)return 1;
        if(order==7)return Math.max(.8f,Math.min(2,(zoom-9)*.3f));
        if(order==8)return Math.max(1,Math.min(3,(zoom-10)*.35f));
        float inner=order==9?Math.max(1.4f,Math.min(8,1.4f+(zoom-11)*.8f)):
                    order==11?Math.max(1.8f,Math.min(11,1.8f+(zoom-9)*.85f)):
                    Math.max(2.2f,Math.min(14,2.2f+(zoom-7)*.95f));
        return pass==order?inner+Math.max(1.2f,Math.min(2.5f,inner*.32f)):inner;
    }
    static float labelSize(String layer,int zoom){
        return layer.equals("place")?Math.max(12,Math.min(16,12+(zoom-10)*.45f)):
               layer.equals("water_name")?11.5f:Math.max(10,Math.min(13,10+(zoom-12)*.65f));
    }
}
