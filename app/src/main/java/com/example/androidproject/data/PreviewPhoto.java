package com.example.androidproject.data;

import android.content.Context;
import android.graphics.BitmapFactory;
import java.io.*;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.util.Locale;

/** Download only a public Instagram CDN image already exposed by the public post preview. */
final class PreviewPhoto {
    static File read(Context app,String raw) throws IOException {
        URL url=new URL(raw);String host=url.getHost().toLowerCase(Locale.ROOT);
        if(!"https".equals(url.getProtocol()) || url.getUserInfo()!=null || url.getPort()!=-1 ||
                !(host.endsWith(".cdninstagram.com") || host.endsWith(".fbcdn.net")))
            throw new IOException("미리보기 사진 주소를 확인할 수 없어요.");
        HttpsURLConnection conn=(HttpsURLConnection)url.openConnection();
        conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(5000);conn.setReadTimeout(5000);
        File file=File.createTempFile("post-preview-", ".img", app.getCacheDir());boolean complete=false;
        try {
            if(conn.getResponseCode()!=200 || conn.getContentType()==null || !conn.getContentType().startsWith("image/"))
                throw new IOException("공개 사진을 가져오지 못했어요. 캡처를 선택해 주세요.");
            try(InputStream in=conn.getInputStream();OutputStream out=new FileOutputStream(file)){
                byte[] bytes=new byte[8192];int count,total=0;
                while((count=in.read(bytes))!=-1){total+=count;if(total>8*1024*1024)throw new IOException("사진이 너무 커요. 캡처를 선택해 주세요.");out.write(bytes,0,count);}
            }
            BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeFile(file.getPath(),bounds);
            if(bounds.outWidth<=0 || bounds.outHeight<=0 || (long)bounds.outWidth*bounds.outHeight>24000000L)
                throw new IOException("사진을 읽을 수 없어요. 캡처를 선택해 주세요.");
            complete=true;return file;
        }finally{conn.disconnect();if(!complete)file.delete();}
    }
}
