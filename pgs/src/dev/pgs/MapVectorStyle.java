package dev.pgs;

/** Semantic cartography, shared by the Android painter and the host visual review.
 * Colors distinguish urban land, vegetation, water and the road hierarchy.
 * This is an original OpenMapTiles style, not copied Google tiles. */
final class MapVectorStyle {
    static final int PASS_COUNT=15;
    private MapVectorStyle(){}
    static int theme(boolean dark,int light,int night){return dark?night:light;}
    static int background(boolean dark){return theme(dark,0xffe9f3e4,0xff172b32);}
    static int loading(boolean dark){return theme(dark,0xffe8edef,0xff1b252b);}
    static int label(boolean dark){return theme(dark,0xff31525d,0xffd9e9ed);}
    static int halo(boolean dark){return theme(dark,0xfff7fbf4,0xff17262b);}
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
                case "cemetery":case "recreation_ground":case "allotments":return theme(dark,0xffcbe8bc,0xff26483c);
                case "commercial":case "industrial":case "retail":return theme(dark,0xffdce8e1,0xff26383f);
                case "hospital":case "school":case "university":return theme(dark,0xffe2ecdf,0xff2a3b40);
                default:return theme(dark,0xffe1edde,0xff22353c);
            }
        }
        if(order==1){
            switch(f.kind){
                case "wood":return theme(dark,0xffb5dfa9,0xff285445);
                case "grass":return theme(dark,0xffcde9bf,0xff26463d);
                case "sand":return theme(dark,0xfff1ecd6,0xff494b3e);
                case "ice":return theme(dark,0xffedf6f9,0xff40525b);
                case "rock":return theme(dark,0xffdde3d8,0xff34464a);
                default:return theme(dark,0xffd3e5c5,0xff29443d);
            }
        }
        if(order==2)return theme(dark,0xffbde7b1,0xff215344);
        if(order==3||order==5)return theme(dark,0xff8bd8ed,0xff16465c);
        if(order==4)return theme(dark,0xffcedbd2,0xff344850);
        if(order==6)return theme(dark,0xff91aaa9,0xff526c73);
        if(order==7)return theme(dark,0xff91aeb0,0xff6c868d);
        if(order==8)return theme(dark,0xffa3c8ad,0xff446b60);
        // Casing creates a continuous street network and inner strokes keep roads
        // visually distinct from grass even at busy junctions.
        if(order==9)return pass==order?theme(dark,0xffa4c1b5,0xff405c63):theme(dark,0xfff5faf1,0xff718c91);
        if(order==11)return pass==order?theme(dark,0xff87ada9,0xff496970):theme(dark,0xffd9eee7,0xff89a9ad);
        return pass==order?theme(dark,0xff719d9f,0xff50747d):theme(dark,0xffcae6e0,0xff9ebfc0);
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
