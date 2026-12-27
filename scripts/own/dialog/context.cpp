// Aggregate suffix and topic counts. No sample lines or document positions are exported.
// Input consists of the normalized, training-only clauses from phrases.py.
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <fstream>
#include <iostream>
#include <sstream>
#include <unordered_map>
#include <vector>
using namespace std;
using Id = int32_t;
using Key = uint64_t;
struct Row { Key hash; int start, total; };
struct Pair { Id word, count; };
constexpr Key seed=1469598103934665603ULL;
Key extend(Key hash,Id i) {return (hash ^ (uint32_t)i) * 1099511628211ULL;}
int main(int argc,char **argv) {
    if(argc!=2) return 1;
    vector<int> tokens(1,0), freq(1,0);
    vector<string> words(1,"");
    unordered_map<string,int> ids;
    for(string line; getline(cin,line);){
        istringstream row(line);
        for(string word;row>>word;){
            auto [i,added]=ids.emplace(word,words.size());
            if(added){words.push_back(word);freq.push_back(0);}
            freq[i->second]++;
            tokens.push_back(i->second);
        }
        tokens.push_back(0);
    }
    vector<string> lex(1,"");
    for(size_t i=1;i<words.size();i++) if(freq[i]>=3 && words[i].size()<65)lex.push_back(words[i]);
    sort(lex.begin(),lex.end());
    vector<int> remap(words.size(),-1), count(lex.size());
    remap[0]=0;
    for(size_t i=1;i<lex.size();i++){
        auto source=ids.at(lex[i]);remap[source]=i;count[i]=freq[source];
    }
    for(auto &id:tokens) id=remap[id];
    ids.clear();
    // Older, nonadjacent lexical cues help distinguish the topic behind identical short prefixes.
    // Sort compact integer pairs in batches instead of keeping a hash table for every word.
    vector<vector<int>> neighbours(lex.size());
    int ceiling=tokens.size()/180;
    for(int i=1;i<(int)tokens.size();i++){
        int next=tokens[i];
        if(next<=0 || count[next]>ceiling) continue;
        for(int j=i-1;j>=0 && j>=i-128 && tokens[j];j--){
            int anchor=tokens[j];
            if(i-j<3 || anchor<=0 || count[anchor]>ceiling || anchor==next) continue;
            neighbours[anchor].push_back(next);
        }
    }
    vector<Pair> topics;
    vector<int> topicStart;
    for(auto &v:neighbours){
        topicStart.push_back(topics.size());
        sort(v.begin(),v.end());
        vector<Pair> best;
        for(size_t i=0,end;i<v.size();i=end){
            end=i+1;while(end<v.size() && v[end]==v[i])end++;
            if(end-i<3)continue;
            double n=end-i;
            double lift = (n-1)*tokens.size()/(count[v[i]]*(v.size()+40.));
            if(lift>2) best.push_back({v[i],int(1000*log(lift)*n/(n+5))});
        }
        if(best.size()>48){
            partial_sort(best.begin(),best.begin()+48,best.end(),[](auto a,auto b){return a.count>b.count;});
            best.resize(48);
        }
        sort(best.begin(),best.end(),[](auto a,auto b){return a.word<b.word;});
        topics.insert(topics.end(),best.begin(),best.end());
    }
    topicStart.push_back(topics.size());
    neighbours.clear();
    // Partition recursively by one more preceding word. Stop as soon as evidence runs out.
    vector<int> positions;
    for(int i=1;i<(int)tokens.size();i++) positions.push_back(i);
    vector<Row> rows;
    vector<Pair> arcs;
    vector<int> hits(lex.size(),0), touched;
    auto build=[&](auto &self,int left,int right,int depth,Key hash)->void{
        int off=arcs.size();
        for(int i=left;i<right;i++){
            int id=tokens[positions[i]];
            if(id>0 && hits[id]++==0)touched.push_back(id);
        }
        sort(touched.begin(),touched.end());
        for(auto id:touched){
            if(hits[id]>=2)arcs.push_back({id,hits[id]});
            hits[id]=0;
        }
        touched.clear();
        int len=arcs.size()-off;
        if(!len)return;
        // A sentinel after the sorted arcs holds the most frequent unconditional answer.
        int top=max_element(arcs.begin()+off,arcs.end(),[](auto a,auto b){return a.count<b.count;})-arcs.begin();
        arcs.push_back({-len,top});
        rows.push_back({hash,int(arcs.size())-1,right-left});
        if(depth>=24)return;
        auto get=[&](int i){return tokens[i-depth-1];};
        sort(positions.begin()+left,positions.begin()+right,[&](int a,int b){return get(a)<get(b);});
        for(int i=left,end;i<right;i=end){
            int id=get(positions[i]);end=i+1;
            while(end<right && get(positions[end])==id)end++;
            if(id>0 && end-i>=3)self(self,i,end,depth+1,extend(hash,id));
        }
    };
    build(build,0,positions.size(),0,seed);
    sort(rows.begin(),rows.end(),[](auto a,auto b){return int64_t(a.hash)<int64_t(b.hash);});
    for(size_t i=1;i<rows.size();i++)if(rows[i].hash==rows[i-1].hash)return 2;
    ofstream out(argv[1],ios::binary);
    auto put=[&](int32_t n){ out.write((char*)&n,4); };
    auto emit=[&](auto &v){out.write((char*)v.data(),v.size()*sizeof(v[0]));};
    static_assert(sizeof(Row)==16 && sizeof(Pair)==8);
    put(0x48345831);put(lex.size());put(rows.size());put(arcs.size());put(topics.size());
    for(auto &s:lex){put(s.size());out<<s;}
    emit(topicStart);emit(topics);emit(rows);emit(arcs);
    cerr<<argv[1]<<" vocabulary "<<lex.size()<<" rows "<<rows.size()<<" topics "<<topics.size()<<" bytes "<<out.tellp()<<endl;
    return !out;
}
