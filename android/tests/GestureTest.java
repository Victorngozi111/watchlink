package com.watchlink.community;

public class GestureTest {
  static void check(boolean value) {
    if(!value)throw new AssertionError();
  }
  static boolean stroke(OpeningGesture g,int kind,long start) {
    float x=kind==7?295:5;
    g.begin(x,10,start);
    return g.end(x+(kind==4?-80:0),10+(kind==2?-90:kind==3?90:0),
      start+(kind==1?700:100),300,620);
  }
  public static void main(String[] args) {
    for(int k=0;k<8;k++){
      OpeningGesture g=new OpeningGesture(k,2,3);
      if(k==5){
        for(int j=0;j<2;j++){
          g.begin(190,100,j*1000);
          for(int i=1;i<32;i++){
            double angle=i*Math.PI/16*(j==0?1:-1);
            g.move(100+(float)Math.cos(angle)*90,100+(float)Math.sin(angle)*90);
          }
          check(g.end(190,100,j*1000+800,300,620)==(j==1));
        }
        g.begin(0,0,5000);
        g.move(100,100);
        check(!g.end(0,0,5200,300,620)&&g.count==0);
      } else {
        check(!stroke(g,k,0));
        check(!stroke(g,k,5000));
        check(stroke(g,k,6000));
        check(!stroke(g,k,7000));
        check(!stroke(g,k==2?3:2,8000)&&g.count==0);
      }
    }
    System.out.println("All eight gestures passed");
  }
}
