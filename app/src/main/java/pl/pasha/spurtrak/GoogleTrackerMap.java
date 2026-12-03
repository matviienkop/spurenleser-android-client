package pl.pasha.spurtrak;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import com.google.android.gms.maps.*;
import com.google.android.gms.maps.model.*;
import org.json.*;
import java.time.*;
import java.util.*;

final class GoogleTrackerMap {
    final MapView view;
    private GoogleMap map;
    private final Map<String,LatLng> locations = new HashMap<>();
    private JSONArray route = new JSONArray();
    private Marker cursor;
    private int cursorIndex=-1;
    private String routeKey="";
    private boolean destroyed;
    GoogleTrackerMap(Activity activity,Runnable ready) {
        view = new MapView(activity); view.onCreate(null);
        view.getMapAsync(result -> {
            if (destroyed) return;
            map = result; map.getUiSettings().setMapToolbarEnabled(false); map.getUiSettings().setZoomControlsEnabled(true);
            map.setOnMapLoadedCallback(() -> android.util.Log.d("SpurtrakMap", "Google map tiles loaded"));
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(50,20),4)); ready.run();
        });
    }
    void padding(int top,int bottom) { if(map!=null)map.setPadding(0,top,0,bottom); }
    void render(JSONArray markers,String selected,JSONArray points,boolean fit) {
        if (map==null) return;
        String key=selected+points.length()+points.optJSONArray(0)+points.optJSONArray(points.length()-1); if(!key.equals(routeKey))cursorIndex=-1; routeKey=key;
        map.clear(); cursor=null; locations.clear(); route=points;
        List<LatLng> bounds = new ArrayList<>();
        for(int i=0;i<markers.length();i++) {
            JSONObject marker=markers.optJSONObject(i); LatLng position=new LatLng(marker.optDouble("lat"),marker.optDouble("lon"));
            locations.put(marker.optString("id"),position); bounds.add(position);
            map.addMarker(new MarkerOptions().position(position).title(marker.optString("name")).icon(BitmapDescriptorFactory.defaultMarker(marker.optString("id").equals(selected) ? BitmapDescriptorFactory.HUE_GREEN : BitmapDescriptorFactory.HUE_AZURE)));
        }
        if(points.length()>0) {
            bounds.clear(); List<LatLng> segment=new ArrayList<>(); Instant previous=null;
            for(int i=0;i<points.length();i++) {
                JSONArray point=points.optJSONArray(i); LatLng position=new LatLng(point.optDouble(0),point.optDouble(1)); Instant at=Instant.parse(point.optString(2));
                if(previous!=null && Duration.between(previous,at).compareTo(Duration.ofMinutes(30))>0) { line(segment); segment.clear(); }
                segment.add(position); bounds.add(position); previous=at;
            }
            line(segment);
            map.addMarker(new MarkerOptions().position(bounds.get(0)).title("Начало маршрута").icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN)));
            map.addMarker(new MarkerOptions().position(bounds.get(bounds.size()-1)).title("Конец маршрута"));
        }
        if(cursorIndex>=0)point(cursorIndex,false);
        if(fit && !bounds.isEmpty()) view.post(() -> {
            if(destroyed || view.getWidth()==0 || view.getHeight()==0)return;
            LatLngBounds.Builder builder=new LatLngBounds.Builder(); for(LatLng position:bounds)builder.include(position);
            map.moveCamera(bounds.size()==1 ? CameraUpdateFactory.newLatLngZoom(bounds.get(0),16) : CameraUpdateFactory.newLatLngBounds(builder.build(),64));
            if(map.getCameraPosition().zoom>16)map.moveCamera(CameraUpdateFactory.zoomTo(16));
        });
    }
    private void line(List<LatLng> points) { if(points.size()>1)map.addPolyline(new PolylineOptions().addAll(points).color(Color.rgb(20,107,224)).width(9)); }
    void focus(String id) { if(map!=null && locations.containsKey(id))map.animateCamera(CameraUpdateFactory.newLatLngZoom(locations.get(id),16)); }
    void point(int index) { point(index,true); }
    private void point(int index,boolean pan) {
        cursorIndex=index;
        if(map==null)return; JSONArray point=route.optJSONArray(index); if(point==null)return;
        LatLng position=new LatLng(point.optDouble(0),point.optDouble(1)); if(cursor!=null)cursor.remove();
        cursor=map.addMarker(new MarkerOptions().position(position).title("Точка маршрута").icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_VIOLET))); if(pan)map.animateCamera(CameraUpdateFactory.newLatLng(position));
    }
    void start() { view.onStart(); }
    void resume() { view.onResume(); }
    void pause() { view.onPause(); }
    void stop() { view.onStop(); }
    void lowMemory() { view.onLowMemory(); }
    void destroy() { destroyed=true; view.onDestroy(); }
}
