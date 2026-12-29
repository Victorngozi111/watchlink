package com.watchlink.community;

final class OpeningGesture {
  static final String[] NAMES = {"Tap", "Hold", "Swipe up", "Swipe down", "Swipe left", "Circle", "Top left", "Top right"};
  final int type, repeats, seconds;
  int count;
  private long start, down;
  private float x, y, maxDistance, left, right, top, bottom;
  private final float[] xs = new float[512], ys = new float[512];
  private int size;

  OpeningGesture(int type, int repeats, int seconds) {
    this.type = type;
    this.repeats = repeats;
    this.seconds = seconds;
  }

  void begin(float x, float y, long now) {
    if (count == 0 || now - start > seconds * 1000L) {
      start = now;
      count = 0;
    }
    down = now;
    left = right = this.x = x;
    top = bottom = this.y = y;
    size = 0;
    maxDistance = 0;
    move(x,y);
  }

  void move(float a, float b) {
    maxDistance = Math.max(maxDistance, (float)Math.hypot(a-x,b-y));
    left = Math.min(left,a);
    right = Math.max(right,a);
    top = Math.min(top,b);
    bottom = Math.max(bottom,b);
    if (size < xs.length) {
      xs[size] = a;
      ys[size++] = b;
    }
  }

  private boolean circle() {
    double w = right-left, h = bottom-top;
    if (Math.min(w,h)<56 || Math.max(w,h)>1.9*Math.min(w,h) ||
        Math.hypot(xs[size-1]-x,ys[size-1]-y) > .38*Math.max(w,h)) return false;
    double angle = 0, prev = 0;
    for (int i=0;i<size;i++) {
      double a = (xs[i]-left)/w-.5, b = (ys[i]-top)/h-.5;
      if (Math.hypot(a,b)<.21) return false;
      double next = Math.atan2(b,a);
      if (i>0) angle += Math.IEEEremainder(next-prev, 2*Math.PI);
      prev = next;
    }
    return Math.abs(angle)>5.25;
  }

  boolean end(float a, float b, long now, float width, float height) {
    move(a,b);
    boolean tap = maxDistance<20 && now-down<500;
    float dx = a-x, dy = b-y;
    boolean valid;
    switch(type) {
      case 0: valid=tap; break;
      case 1: valid=maxDistance<20 && now-down>=500; break;
      case 2: valid=dy < -56 && -dy>Math.abs(dx); break;
      case 3: valid=dy > 56 && dy>Math.abs(dx); break;
      case 4: valid=dx < -56 && -dx>Math.abs(dy); break;
      case 5: valid=circle(); break;
      case 6: valid=tap && x<width*.35 && y<height*.3; break;
      case 7: valid=tap && x>width*.65 && y<height*.3; break;
      default: valid=false;
    }
    if (!valid || now-start>seconds*1000L) count=0;
    else if (++count==repeats) {
      count=0;
      return true;
    }
    return false;
  }
}
