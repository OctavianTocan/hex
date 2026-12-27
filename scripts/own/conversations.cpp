// Fit a conditional conversation model. A row is keyed by up to three complete
// words and the next fragment, including an empty fragment at a word boundary.
// Consecutive clauses never share context. A stop counts against continuing.
#include <algorithm>
#include <array>
#include <fstream>
#include <iostream>
#include <sstream>
#include <string>
#include <unordered_map>
#include <vector>
using namespace std;

struct Best {
    int first = -1, count = 0, runner = 0;
    void put(int id, int weight) {
        if (weight > count) {
            first = id;
            runner = count;
            count = weight;
        } else
            runner = max(runner, weight);
    }
};
struct Row {
    int samples = 0;
    array<Best, 2> lengths;
};

int main(int argc, char **argv) {
    if (argc != 2) return 1;
    unordered_map<string, int> ids;
    vector<string> words{""};
    vector<int> tokens, starts;
    for (string line; getline(cin, line);) {
        istringstream row(line);
        for (string word; row >> word;) {
            auto [entry, added] = ids.emplace(word, words.size());
            if (added) words.push_back(word);
            starts.push_back(tokens.size());
            tokens.push_back(entry->second);
        }
        tokens.push_back(0);
    }
    tokens.resize(tokens.size() + 7);
    sort(starts.begin(), starts.end(), [&](int a, int b) {
        for (int k = 0; k < 6; k++) {
            if (tokens[a + k] != tokens[b + k]) return tokens[a + k] < tokens[b + k];
            if (!tokens[a + k]) break;
        }
        return false;
    });
    auto same = [&](int a, int b, int n) {
        for (int k = 0; k < n; k++)
            if (!tokens[a + k] || tokens[a + k] != tokens[b + k]) return false;
        return true;
    };
    vector<string> rows;
    for (int n = 0; n <= 3; n++)
        for (int i = 0, end; i < (int)starts.size(); i = end) {
            end = i + 1;
            while (end < (int)starts.size() && same(starts[i], starts[end], n))
                ++end;
            if (end - i < 3) continue;
            unordered_map<string, Row> bag;
            for (int j = i, stop; j < end; j = stop) {
                const int pos = starts[j] + n;
                const auto &w = words[tokens[pos]];
                stop = j + 1;
                while (stop < end && tokens[starts[stop] + n] == tokens[pos])
                    ++stop;
                Best pair, triple;
                if (tokens[pos])
                    for (int b = j, after; b < stop; b = after) {
                        after = b + 1;
                        while (after < stop && tokens[starts[after] + n + 1] == tokens[starts[b] + n + 1])
                            ++after;
                        if (!tokens[starts[b] + n + 1]) continue;
                        pair.put(starts[b] + n, after - b);
                        for (int c = b, last; c < after; c = last) {
                            last = c + 1;
                            while (last < after && tokens[starts[last] + n + 2] == tokens[starts[c] + n + 2])
                                ++last;
                            if (tokens[starts[c] + n + 2]) triple.put(starts[c] + n, last - c);
                        }
                    }
                // Merge both best and runner-up counts to keep ties and uncertainty.
                for (int p = 0, letters = 0; p <= (int)w.size() && letters <= 9; p++) {
                    if (p < (int)w.size() && ((unsigned char)w[p] & 192) == 128) continue;
                    if (letters++ < (n == 0 ? 3 : 0)) continue;
                    auto &row = bag[w.substr(0, p)];
                    row.samples += stop - j;
                    for (auto [k, b] : {make_pair(0, pair), make_pair(1, triple)}) {
                        if (!b.count) continue;
                        auto &s = row.lengths[k];
                        s.put(b.first, b.count);
                        s.runner = max(s.runner, b.runner);
                    }
                }
            }
            string context;
            for (int k = 0; k < n; k++)
                context += words[tokens[starts[i] + k]] + " ";
            for (auto &[prefix, row] : bag) {
                string body;
                for (int k = 0; k <= 1; k++) {
                    const auto &s = row.lengths[k];
                    if (s.count < 3 || s.count * 12 < row.samples ||
                        prefix.size() >= words[tokens[s.first]].size())
                        continue;
                    string phrase;
                    for (int j = 0; j < k + 2; j++)
                        phrase += (j ? " " : "") + words[tokens[s.first + j]];
                    body += "\t" + to_string(s.count) + " " + to_string(s.runner) + " " + phrase;
                }
                if (!body.empty()) rows.push_back(context + prefix + "\t" + to_string(row.samples) + body);
            }
        }
    sort(rows.begin(), rows.end());
    ofstream out(argv[1]);
    for (auto &row : rows)
        out << row << '\n';
    cout << argv[1] << " " << rows.size() << endl;
    return out.flush() ? 0 : 1;
}
