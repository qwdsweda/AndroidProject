// Local integration fixture only: binds loopback and forwards to the disposable worker.
import http from 'node:http';
import {makeGateway} from '../../supabase/functions/moa-api/gateway.mjs';
const gateway=makeGateway({endpoint:'test',providerKey:'test-provider',
  originKey:'local-test-only-long-origin-key-not-for-cloud',teamKey:'local-test-team-key-not-for-production'},
  (address,options)=>{
    const target=new URL(address);
    if(target.hostname!=='test.api.runpod.ai' || options.headers.get('Authorization')!=='Bearer test-provider')
      throw Error('Unexpected upstream');
    return fetch('http://127.0.0.1:18766'+target.pathname+target.search,options);
  });
http.createServer(async(req,res)=>{
  try{
    const bytes=[];let size=0;for await(const chunk of req){if((size+=chunk.length)>65536){res.writeHead(413).end();return;}bytes.push(chunk);}
    const input=new Request('http://127.0.0.1'+req.url,{method:req.method,headers:req.headers,body:bytes.length?Buffer.concat(bytes):undefined});
    const output=await gateway(input);res.writeHead(output.status,Object.fromEntries(output.headers));res.end(Buffer.from(await output.arrayBuffer()));
  }catch{res.writeHead(500).end();}
}).listen(18767,'127.0.0.1',()=>console.log('Disposable team gateway ready on 18767'));
