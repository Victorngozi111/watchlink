function validate(image){
 if(typeof image!=="string"||image.length>8388608)throw Error("Choose a PNG up to 6 MB");
 const b=Buffer.from(image,"base64");
 if(b.length<33||b.subarray(0,8).toString("hex")!=="89504e470d0a1a0a"||b.toString("ascii",12,16)!=="IHDR")throw Error("Invalid PNG");
 const w=b.readUInt32BE(16),h=b.readUInt32BE(20);
 if(!w||!h||w*h>12000000||w>16384||h>16384)throw Error("Choose an image up to 12 megapixels");
 return b;
}
function read(clipboard){
 if(clipboard.availableFormats?.().some(f=>f.startsWith("image/"))){
   const img=clipboard.readImage();
   if(!img.isEmpty()){
     const image=img.toPNG().toString("base64");validate(image);return {image};
   }
 }
 return clipboard.readText();
}
function write(clipboard,value){
 if(typeof value==="string")return clipboard.writeText(value);
 const img=require("electron").nativeImage.createFromBuffer(validate(value.image));
 if(img.isEmpty())throw Error("Could not open the image");
 clipboard.writeImage(img);
}
module.exports={validate,read,write};
