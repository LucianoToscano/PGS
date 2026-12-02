package dev.pgs;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import javax.imageio.ImageIO;

/** Cartography-only host rendering from real PBF; not an Android screen or official map. */
public final class MapVectorStyleVisual {
    public static void main(String[] args) throws Exception {
        Path output=Path.of(args[0]);Files.createDirectories(output);
        for(int i=1;i<args.length;i++){
            Path input=Path.of(args[i]);
            MapVectorData.Tile tile=MapVectorData.decode(Files.readAllBytes(input));
            for(boolean dark:new boolean[]{false,true}){
                BufferedImage image=new BufferedImage(512,512,BufferedImage.TYPE_INT_RGB);
                Graphics2D g=image.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.scale(2,2);g.setColor(new Color(MapVectorStyle.background(dark),true));g.fillRect(0,0,256,256);
                int roads=0;
                for(int pass=0;pass<MapVectorStyle.PASS_COUNT;pass++){
                    for(MapVectorData.Feature f:tile.features){
                        int order=MapVectorStyle.order(f,14);
                        if(!MapVectorStyle.paintInPass(order,pass))continue;
                        Path2D.Float p=new Path2D.Float(Path2D.WIND_NON_ZERO);
                        for(int part=0;part<f.parts.length;part++){
                            int start=f.parts[part],end=part+1<f.parts.length?f.parts[part+1]:f.xy.length/2;
                            for(int v=start;v<end;v++){
                                float x=f.xy[2*v]*256f/f.extent,y=f.xy[2*v+1]*256f/f.extent;
                                if(v==start)p.moveTo(x,y);else p.lineTo(x,y);
                            }
                            if(f.type==3)p.closePath();
                        }
                        g.setColor(new Color(MapVectorStyle.ink(f,order,pass,dark),true));
                        if(f.type==3)g.fill(p);
                        else{
                            g.setStroke(new BasicStroke(MapVectorStyle.width(order,pass,14),BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                            g.draw(p);
                            if(MapVectorStyle.road(order)&&pass==order+1)roads++;
                        }
                    }
                }
                g.dispose();
                HashSet<Integer> colors=new HashSet<>();
                for(int y=0;y<512;y+=4)for(int x=0;x<512;x+=4)colors.add(image.getRGB(x,y));
                if(roads==0||colors.size()<20)throw new AssertionError("Urban tile has insufficient visual variation");
                String filename=input.getFileName().toString().replace(".pbf","")+(dark?"-dark":"-light")+".png";
                ImageIO.write(image,"png",output.resolve(filename).toFile());
                System.out.println(filename+": road shapes="+roads+", sampled colors="+colors.size());
            }
        }
    }
}
